package com.nominori.helpdesk.plugin.client

import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.time.Duration
import java.time.Instant
import java.util.HexFormat
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** A call to a plugin failed. [retryable]: network error, timeout, HTTP 5xx or 429. The message is safe to show to admins. */
class PluginCallException(message: String, val retryable: Boolean = false) : RuntimeException(message)

/**
 * HTTP calls to plugins. Every call has a deadline that includes reading the answer and a size limit, and redirects are
 * not followed, so a broken plugin cannot hold up Helpdesk or send it elsewhere.
 *
 * Calls other than the manifest are signed: `X-Helpdesk-Signature: v1=<hex HMAC-SHA256>` over
 * `<timestamp>.<path>.<body>`, with the timestamp (Unix seconds) in `X-Helpdesk-Timestamp`.
 */
@Component
class PluginClient(private val json: JsonMapper) {
    private val http = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()

    fun get(baseUrl: String, path: String, timeout: Duration, maxBytes: Int): String =
        send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET(), timeout, maxBytes)

    /** Posts [body] as JSON and answers the JSON response, or null when the response is empty. */
    fun post(baseUrl: String, path: String, secret: String, body: Any, timeout: Duration, maxBytes: Int = 1024 * 1024): JsonNode? {
        val payload = json.writeValueAsString(body)
        val timestamp = Instant.now().epochSecond.toString()
        val request = HttpRequest.newBuilder(URI.create(baseUrl + path))
            .header("Content-Type", "application/json")
            .header("X-Helpdesk-Timestamp", timestamp)
            .header("X-Helpdesk-Signature", "v1=" + sign(secret, timestamp, path, payload))
            .POST(HttpRequest.BodyPublishers.ofString(payload))
        val response = send(request, timeout, maxBytes)
        if (response.isBlank()) return null
        return runCatching { json.readTree(response) }.getOrElse { throw PluginCallException("The plugin answered with invalid JSON") }
    }

    private fun send(builder: HttpRequest.Builder, timeout: Duration, maxBytes: Int): String {
        val request = builder.header("Accept", "application/json").header("User-Agent", "Helpdesk").build()
        val call = http.sendAsync(request) { LimitedBody(maxBytes) }
        val response = try {
            call.get(timeout.toMillis(), TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            call.cancel(true)
            throw PluginCallException("The plugin did not answer within ${timeout.toSeconds()} seconds", retryable = true)
        } catch (e: ExecutionException) {
            generateSequence(e.cause) { it.cause }.filterIsInstance<TooLarge>().firstOrNull()?.let { throw PluginCallException(it.message!!) }
            throw PluginCallException("Could not reach the plugin: ${e.cause?.message ?: e.cause?.javaClass?.simpleName}".take(300), retryable = true)
        } catch (e: InterruptedException) {
            call.cancel(true)
            throw e
        }
        val body = response.body().decodeToString()
        val status = response.statusCode()
        if (status !in 200..299) throw PluginCallException("The plugin answered HTTP $status: ${body.take(300)}", retryable = status >= 500 || status == 429)
        return body
    }

    private class TooLarge(max: Int) : IOException("The plugin's answer is larger than ${max / 1024} KB")

    private class LimitedBody(private val max: Int) : HttpResponse.BodySubscriber<ByteArray> {
        private val result = CompletableFuture<ByteArray>()
        private val out = ByteArrayOutputStream()
        private lateinit var subscription: Flow.Subscription

        override fun getBody(): CompletionStage<ByteArray> = result
        override fun onSubscribe(s: Flow.Subscription) {
            subscription = s
            s.request(Long.MAX_VALUE)
        }
        override fun onNext(buffers: List<ByteBuffer>) {
            if (result.isDone) return
            for (b in buffers) {
                if (out.size() + b.remaining() > max) {
                    subscription.cancel()
                    result.completeExceptionally(TooLarge(max))
                    return
                }
                out.write(ByteArray(b.remaining()).also(b::get))
            }
        }
        override fun onError(t: Throwable) { result.completeExceptionally(t) }
        override fun onComplete() { result.complete(out.toByteArray()) }
    }

    companion object {
        fun sign(secret: String, timestamp: String, path: String, body: String): String {
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(), "HmacSHA256")) }
            return HexFormat.of().formatHex(mac.doFinal("$timestamp.$path.$body".toByteArray()))
        }
    }
}
