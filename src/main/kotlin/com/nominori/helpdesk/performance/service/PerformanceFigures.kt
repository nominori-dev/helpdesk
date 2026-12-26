package com.nominori.helpdesk.performance.service

import com.nominori.helpdesk.performance.dto.PerformanceData
import com.nominori.helpdesk.performance.dto.PerformanceEndpoint
import com.nominori.helpdesk.performance.dto.PerformancePoint
import com.nominori.helpdesk.performance.dto.PerformanceSummary
import com.nominori.helpdesk.performance.prometheus.AppFigures
import com.nominori.helpdesk.performance.prometheus.PrometheusClient
import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.ceil
import kotlin.math.roundToLong

/** Calculates the figures of a period with a handful of PromQL queries (ADR-0014). */
@Component
class PerformanceFigures(private val prometheus: PrometheusClient) {

    /** [from] and [to] are full minutes. */
    fun of(sourceId: Long, from: Long, to: Long): PerformanceData {
        val totalMinutes = ((to - from) / MINUTE_MS).toInt()
        val stepMs = (totalMinutes + MAX_POINTS - 1) / MAX_POINTS * MINUTE_MS
        val steps = ((to - from + stepMs - 1) / stepMs).toInt()
        return PerformanceData(
            from, to, (stepMs / 1000).toInt(), summary(sourceId, to, totalMinutes),
            summary(sourceId, from, totalMinutes).takeIf { it.measuredMinutes > 0 },
            points(sourceId, from, steps, stepMs), endpoints(sourceId, to, totalMinutes),
        )
    }

    /** The [minutes] before [to]. */
    private fun summary(sourceId: Long, to: Long, minutes: Int): PerformanceSummary {
        val m = Metrics(sourceId, "${minutes}m")
        val v = prometheus.query(
            named(
                // Finer than a minute, or a minute measured in part would lower every rate.
                "seconds" to "$STEP_SECONDS * count_over_time(max(${m.of("up")})[${m.range}:${STEP_SECONDS}s])",
                "availability" to "sum(sum_over_time(${m.over("up")})) / sum(count_over_time(${m.over("up")}))",
                "restarts" to "sum(changes(${m.over("start_time_seconds")}))",
                "requests" to m.increase("requests_total"),
                "peak" to "max_over_time(sum(rate(${m.of("requests_total")}[1m]))[${m.range}:1m])",
                "clientErrors" to m.increase("client_errors_total"),
                "serverErrors" to m.increase("server_errors_total"),
                "requestSeconds" to m.increase("request_seconds_total"),
                "p50" to m.quantile(0.5), "p95" to m.quantile(0.95), "p99" to m.quantile(0.99),
                "latencyMax" to m.max("request_seconds_max"),
                "cpuAvg" to m.avg("cpu_ratio"), "cpuMax" to m.max("cpu_ratio"),
                "heapAvg" to m.avg("heap_bytes"), "heapMax" to m.max("heap_bytes"), "heapLimit" to m.max("heap_limit_bytes"),
                "gc" to m.increase("gc_seconds_total"),
                "threads" to m.max("threads"),
                "dbActive" to m.max("db_active"), "dbPending" to m.max("db_pending"), "dbLimit" to m.max("db_limit"),
                "errorLogs" to m.increase("error_logs_total"),
            ),
            to,
        ).mapNotNull { s -> s.values.values.firstOrNull()?.let { s.labels.getValue(NAME) to it.compact() } }.toMap()

        val seconds = v["seconds"] ?: 0.0
        val requests = v["requests"]
        fun perRequest(name: String) = v[name]?.takeIf { requests != null && requests >= 1 }?.let { (it / requests!!).compact() }
        return PerformanceSummary(
            measuredMinutes = ceil(seconds / 60).toInt().coerceAtMost(minutes), totalMinutes = minutes, availability = v["availability"],
            restarts = v["restarts"]?.toInt() ?: 0,
            requests = requests?.roundToLong(),
            // Prometheus extrapolates at the edges, which could lift a short period's average above its peak.
            requestRate = requests?.takeIf { seconds > 0 }?.let { (it / seconds).compact().coerceAtMost(v["peak"] ?: it) },
            requestRatePeak = v["peak"],
            clientErrors = v["clientErrors"]?.roundToLong(), serverErrors = v["serverErrors"]?.roundToLong(),
            errorRate = perRequest("serverErrors"), latencyAvg = perRequest("requestSeconds"),
            latencyP50 = v["p50"], latencyP95 = v["p95"], latencyP99 = v["p99"], latencyMax = v["latencyMax"],
            cpuAvg = v["cpuAvg"], cpuMax = v["cpuMax"], heapAvg = v["heapAvg"], heapMax = v["heapMax"], heapLimit = v["heapLimit"],
            gcShare = v["gc"]?.takeIf { seconds > 0 }?.let { (it / seconds).compact() },
            threadsMax = v["threads"], dbActiveMax = v["dbActive"], dbPendingMax = v["dbPending"], dbLimit = v["dbLimit"],
            errorLogs = v["errorLogs"]?.roundToLong(),
        )
    }

    private fun points(sourceId: Long, from: Long, steps: Int, stepMs: Long): List<PerformancePoint> {
        val m = Metrics(sourceId, "${stepMs / MINUTE_MS}m")
        // Each value covers the step that ends at its time.
        val series = prometheus.queryRange(
            named(
                "requests" to "sum(rate(${m.over("requests_total")}))",
                "errors" to "${m.increase("server_errors_total")} / ${m.increase("requests_total")}",
                "latency" to "${m.increase("request_seconds_total")} / ${m.increase("requests_total")}",
                "p95" to m.quantile(0.95),
                "cpu" to m.avg("cpu_ratio"), "heap" to m.avg("heap_bytes"),
                "gc" to "sum(rate(${m.over("gc_seconds_total")}))",
                "threads" to m.avg("threads"), "db" to m.avg("db_active"),
            ),
            from + stepMs, from + steps * stepMs, stepMs,
        ).associate { it.labels.getValue(NAME) to it.values }
        return List(steps) { i ->
            val at = from + i * stepMs
            fun v(name: String) = series[name]?.get(at + stepMs)?.compact()
            PerformancePoint(at, v("requests"), v("errors"), v("latency"), v("p95"), v("cpu"), v("heap"), v("gc"), v("threads"), v("db"))
        }
    }

    private fun endpoints(sourceId: Long, to: Long, minutes: Int): List<PerformanceEndpoint> {
        val m = Metrics(sourceId, "${minutes}m")
        fun increase(name: String) = "sum by (method, uri) (increase(${m.over(name)}))"
        val rows = prometheus.query(
            named(
                "requests" to increase("endpoint_requests_total"), "errors" to increase("endpoint_errors_total"),
                "seconds" to increase("endpoint_seconds_total"),
                "max" to "max by (method, uri) (max_over_time(${m.over("endpoint_seconds_max")}))",
            ),
            to,
        ).groupBy { it.labels["method"].orEmpty() to it.labels["uri"].orEmpty() }.mapNotNull { (key, series) ->
            val v = series.associate { it.labels.getValue(NAME) to (it.values.values.firstOrNull() ?: 0.0) }
            Row(key.first, key.second, v["requests"] ?: 0.0, v["errors"] ?: 0.0, v["seconds"] ?: 0.0, v["max"] ?: 0.0)
                .takeIf { it.requests.roundToLong() > 0 }
        }.sortedByDescending { it.seconds }
        val total = rows.sumOf { it.seconds }
        val rest = rows.drop(MAX_ENDPOINTS)
        val other = if (rest.isEmpty()) emptyList() else listOf(
            Row("*", "*", rest.sumOf { it.requests }, rest.sumOf { it.errors }, rest.sumOf { it.seconds }, rest.maxOf { it.max }),
        )
        return (rows.take(MAX_ENDPOINTS) + other).map {
            PerformanceEndpoint(
                it.method, it.uri, it.requests.roundToLong(), it.errors.roundToLong(), (it.seconds / it.requests).compact(),
                it.max.compact(), if (total > 0) (it.seconds / total).compact() else 0.0,
            )
        }
    }

    private class Row(val method: String, val uri: String, val requests: Double, val errors: Double, val seconds: Double, val max: Double)

    /** PromQL parts for one source; [range] is a duration like `60m`. */
    private class Metrics(sourceId: Long, val range: String) {
        private val selector = "{source=\"$sourceId\"}"
        fun of(name: String) = "${AppFigures.PREFIX}$name$selector"
        fun over(name: String) = "${of(name)}[$range]"
        fun increase(name: String) = "sum(increase(${over(name)}))"
        fun avg(name: String) = "avg(avg_over_time(${over(name)}))"
        fun max(name: String) = "max(max_over_time(${over(name)}))"
        fun quantile(q: Double) = "histogram_quantile($q, sum by (le) (increase(${over("request_seconds_bucket")})))"
    }

    companion object {
        const val MINUTE_MS = 60_000L
        private const val STEP_SECONDS = 15
        private const val MAX_POINTS = 120
        private const val MAX_ENDPOINTS = 20
        private const val NAME = "figure"

        /** All expressions as one query; the label [NAME] tells the results apart. */
        private fun named(vararg expressions: Pair<String, String>) =
            expressions.joinToString(" or ") { (name, e) -> "label_replace($e, \"$NAME\", \"$name\", \"\", \"\")" }

        /** Six significant digits: more would only pretend precision. */
        private fun Double.compact() = if (this == 0.0) this else BigDecimal(this).round(MathContext(6)).toDouble()
    }
}
