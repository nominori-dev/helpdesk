package com.nominori.helpdesk.performance.prometheus

import com.nominori.helpdesk.performance.service.PerformanceProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.TimeUnit

/** Prometheus is not reachable or could not answer. */
class PrometheusException(message: String) : RuntimeException(message)

/** Labels of a result and its values by time (epoch milliseconds). NaN and infinite values are left out. */
data class Series(val labels: Map<String, String>, val values: Map<Long, Double>)

/** Queries Prometheus' HTTP API. */
@Component
class PrometheusClient(props: PerformanceProperties, private val json: JsonMapper) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val base = props.prometheusUrl.trim().trimEnd('/')
    private val http by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build() }

    fun ready(): Boolean = try {
        http.sendAsync(HttpRequest.newBuilder(URI.create("$base/-/ready")).GET().build(), HttpResponse.BodyHandlers.discarding())
            .get(3, TimeUnit.SECONDS).statusCode() == 200
    } catch (e: InterruptedException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** The value of [query] at [at]. */
    fun query(query: String, at: Long): List<Series> = post("query", mapOf("query" to query, "time" to seconds(at)))

    /** The values of [query] every [stepMs] from [from] to [to], both included. */
    fun queryRange(query: String, from: Long, to: Long, stepMs: Long): List<Series> =
        post("query_range", mapOf("query" to query, "start" to seconds(from), "end" to seconds(to), "step" to seconds(stepMs)))

    private fun post(path: String, params: Map<String, String>): List<Series> {
        val form = params.entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8)}" }
        val req = HttpRequest.newBuilder(URI.create("$base/api/v1/$path"))
            .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form)).build()
        val res = try {
            http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).get(QUERY_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            log.warn("Prometheus does not answer: {}", (e.cause ?: e).toString())
            throw PrometheusException("Prometheus does not answer")
        }
        if (res.statusCode() != 200) {
            log.warn("Prometheus query failed with HTTP {}: {}", res.statusCode(), res.body().take(500))
            throw PrometheusException("Prometheus could not answer the query (HTTP ${res.statusCode()})")
        }
        return json.readTree(res.body()).path("data").path("result").toList().map(::series)
    }

    private fun series(node: JsonNode): Series {
        val labels = node.path("metric").properties().associate { (k, v) -> k to v.asString() }
        val points = if (node.has("values")) node.path("values").toList() else listOf(node.path("value"))
        val values = points.mapNotNull { p ->
            p.path(1).asString("").toDoubleOrNull()?.takeIf { it.isFinite() }?.let { Math.round(p.path(0).asDouble() * 1000) to it }
        }
        return Series(labels, values.toMap())
    }

    private fun seconds(ms: Long) = "${ms / 1000}.${(ms % 1000).toString().padStart(3, '0')}"

    private companion object {
        const val QUERY_TIMEOUT_SECONDS = 30L
    }
}
