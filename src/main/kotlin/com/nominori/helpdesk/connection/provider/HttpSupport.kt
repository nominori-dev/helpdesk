package com.nominori.helpdesk.connection.provider

import com.nominori.helpdesk.connection.dto.ActionResult
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.time.Duration

/** Shared HTTP client with timeouts, and one retry on transient failures (5xx / IO errors). */
@Component
class HttpSupport(val json: JsonMapper) {
    val client: RestClient = RestClient.builder()
        .requestFactory(
            JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build())
                .apply { setReadTimeout(Duration.ofSeconds(20)) }
        ).build()

    fun run(block: () -> ActionResult): ActionResult {
        var last: ActionResult? = null
        repeat(2) { attempt ->
            try {
                return block()
            } catch (e: RestClientResponseException) {
                last = ActionResult(false, "HTTP ${e.statusCode.value()}: ${e.responseBodyAsString.take(300)}")
                if (!e.statusCode.is5xxServerError) return last
            } catch (e: ResourceAccessException) {
                last = ActionResult(false, "Connection error: ${e.message?.take(300)}")
            } catch (e: Exception) {
                return ActionResult(false, "${e.javaClass.simpleName}: ${e.message?.take(300)}")
            }
            if (attempt == 0) Thread.sleep(1000)
        }
        return last!!
    }

    fun requireHttpUrl(url: String): URI {
        val uri = URI.create(url.trim())
        require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) { "URL must be http(s): $url" }
        return uri
    }

    fun labels(raw: String?): List<String> = raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** Parses "Name: value" lines. */
    fun parseHeaders(raw: String?): List<Pair<String, String>> =
        raw.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val idx = line.indexOf(':')
            require(idx > 0) { "Invalid header line (expected 'Name: value')" }
            val name = line.substring(0, idx).trim()
            require(Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]+").matches(name)) { "Invalid header name: $name" }
            name to line.substring(idx + 1).trim()
        }
}

/** Value of [key], or [default] when missing or blank. */
fun Map<String, String>.value(key: String, default: String = ""): String =
    this[key]?.takeIf { it.isNotBlank() } ?: default
