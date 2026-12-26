package com.nominori.helpdesk.telemetry.live

import com.nominori.helpdesk.telemetry.dto.LogLine
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** HTTP status other than success from the watched application. */
class AppHttpException(val status: Int) : RuntimeException("HTTP $status")

/** What to show for a failed scrape. Never the raw message: the JDK puts a rejected header value, the token, into it. */
fun scrapeError(e: Exception): String = when (e) {
    is AppHttpException -> "HTTP ${e.status}"
    is java.net.http.HttpTimeoutException -> "Timed out"
    is java.net.ConnectException -> "Connection refused"
    is IllegalArgumentException -> "Invalid URL or token"
    else -> e.javaClass.simpleName
}

/**
 * Reads an application's telemetry endpoints for one live session. [authorization] is the `Authorization` header
 * value, held in memory for the session only.
 */
class AppClient(private val authorization: String?, private val http: HttpClient = shared) {

    fun get(url: String, maxBytes: Int): String = request(url, null, maxBytes).let { (status, body, _) ->
        if (status !in 200..299) throw AppHttpException(status)
        body.decodeToString()
    }

    /** GET with an optional Range header: status, body (at most [maxBytes]) and the Content-Range header. */
    fun request(url: String, range: String?, maxBytes: Int): Triple<Int, ByteArray, String?> {
        val req = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).GET()
            .header("Accept", "text/plain;version=0.0.4, application/openmetrics-text;q=0.9, */*;q=0.5")
            .apply { authorization?.let { header("Authorization", it) } }
            .apply { range?.let { header("Range", it) } }
            .build()
        val res = http.send(req, HttpResponse.BodyHandlers.ofInputStream())
        val body = res.body().readBefore(maxBytes)
        return Triple(res.statusCode(), body, res.headers().firstValue("Content-Range").orElse(null))
    }

    companion object {
        private val TIMEOUT = Duration.ofSeconds(5)
        private val BODY_TIMEOUT = Duration.ofSeconds(5)
        private val watchdog: ScheduledExecutorService =
            Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "telemetry-watchdog").apply { isDaemon = true } }
        private val shared: HttpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER).build()

        /** `Authorization` header from a user token: `Bearer <token>` unless it already names a scheme. */
        fun authorization(token: String?): String? {
            val t = token?.trim().orEmpty()
            if (t.isEmpty()) return null
            return if (Regex("^(Bearer|Basic|Token|ApiKey)\\s+\\S", RegexOption.IGNORE_CASE).containsMatchIn(t)) t else "Bearer $t"
        }

        /** Whether [token] can be sent in a header: printable ASCII only. */
        fun validToken(token: String) = token.trim().all { it in ' '..'~' }

        /** Reads at most [max] bytes. The request timeout ends with the headers, so a stalling body needs its own. */
        private fun InputStream.readBefore(max: Int): ByteArray {
            val expired = AtomicBoolean()
            val deadline = watchdog.schedule({ expired.set(true); close() }, BODY_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
            try {
                return use { it.readNBytes(max) }
            } catch (e: IOException) {
                throw if (expired.get()) HttpTimeoutException("Response body timed out") else e
            } finally {
                deadline.cancel(false)
            }
        }
    }
}

/**
 * Follows a log file served over HTTP (Spring Boot `/actuator/logfile`) with Range requests: the first call returns
 * the last [TAIL_BYTES], later calls whatever was appended. A shorter file (rotation) starts over at its tail.
 */
class LogTail(@Volatile var client: AppClient, private val url: String) {
    private var offset = -1L
    private var carry = ""

    fun poll(): List<LogLine> {
        val range = if (offset < 0) "bytes=-$TAIL_BYTES" else "bytes=$offset-"
        val (status, body, contentRange) = client.request(url, range, MAX_CHUNK)
        val total = contentRange?.substringAfter('/')?.toLongOrNull()
        when (status) {
            206 -> {
                val start = contentRange?.substringAfter("bytes ")?.substringBefore('-')?.toLongOrNull() ?: offset
                val first = offset < 0
                offset = start + body.size
                var text = carry + body.decodeToString()
                if (first && start > 0) text = text.substringAfter('\n') // drop the partial first line of the tail
                return split(text)
            }
            416 -> {
                if (total != null && total < offset) { offset = -1; carry = "" } // rotated or truncated
                return emptyList()
            }
            200 -> {
                // Range ignored: the whole file. Emit its tail the first time, then only what was appended.
                val text = body.decodeToString()
                val fresh = if (offset < 0) text.takeLast(TAIL_BYTES).substringAfter('\n')
                else if (body.size >= offset) body.copyOfRange(offset.toInt(), body.size).decodeToString() else text
                offset = body.size.toLong()
                return split(carry + fresh)
            }
            else -> throw AppHttpException(status)
        }
    }

    private fun split(text: String): List<LogLine> {
        val end = text.lastIndexOf('\n')
        carry = if (end < 0) text else text.substring(end + 1)
        if (carry.length > MAX_CHUNK) carry = "" // a "line" this long is not a log line
        if (end < 0) return emptyList()
        return text.substring(0, end).split('\n').map { it.trimEnd('\r') }.filter { it.isNotBlank() }.map {
            LogLine(at = null, level = LEVEL.find(it)?.value?.let { l -> if (l == "WARNING") "WARN" else l }, text = it.take(8_000))
        }
    }

    companion object {
        const val TAIL_BYTES = 16 * 1024
        const val MAX_CHUNK = 256 * 1024
        private val LEVEL = Regex("\\b(TRACE|DEBUG|INFO|WARN|WARNING|ERROR|FATAL)\\b")
    }
}
