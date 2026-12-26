package com.nominori.helpdesk.performance.prometheus

import com.nominori.helpdesk.telemetry.dto.MetricSample

private const val HTTP = "http_server_requests_seconds"

/**
 * One reading of an application reduced to the figures of a performance report, as Prometheus text (ADR-0014).
 * Counters keep their running totals, so Prometheus handles restarts of the application.
 */
class AppFigures(samples: List<MetricSample>) {
    private class Endpoint(var requests: Double = 0.0, var errors: Double = 0.0, var seconds: Double = 0.0, var max: Double = 0.0)

    private val values = LinkedHashMap<String, Double>()
    private val endpoints = LinkedHashMap<Pair<String, String>, Endpoint>()
    private val buckets = LinkedHashMap<String, Double>()

    init {
        // Negative and NaN mean "unknown" in Micrometer (CPU at the start, memory pools without a limit).
        for (s in samples) if (s.value.isFinite() && s.value >= 0) add(s)
    }

    val tooManyEndpoints get() = endpoints.size > MAX_ENDPOINTS

    private fun sum(name: String, v: Double) { values.merge(name, v, Double::plus) }

    private fun add(s: MetricSample) {
        when (s.name) {
            "process_cpu_usage" -> values["cpu_ratio"] = s.value
            "process_start_time_seconds" -> values["start_time_seconds"] = s.value
            "jvm_memory_used_bytes" -> if (s.labels["area"] == "heap") sum("heap_bytes", s.value)
            "jvm_memory_max_bytes" -> if (s.labels["area"] == "heap") sum("heap_limit_bytes", s.value)
            "jvm_gc_pause_seconds_sum" -> sum("gc_seconds_total", s.value)
            "jvm_threads_live_threads" -> values["threads"] = s.value
            "hikaricp_connections_active" -> sum("db_active", s.value)
            "hikaricp_connections_pending" -> sum("db_pending", s.value)
            "hikaricp_connections_max" -> sum("db_limit", s.value)
            "logback_events_total" -> if (s.labels["level"] == "error") sum("error_logs_total", s.value)
            else -> if (s.name.startsWith(HTTP)) addRequests(s)
        }
    }

    private fun addRequests(s: MetricSample) {
        val uri = s.labels["uri"] ?: "UNKNOWN"
        if (uri == "/actuator" || uri.startsWith("/actuator/")) return // mostly Helpdesk's own requests
        if (s.name == "${HTTP}_bucket") {
            s.labels["le"]?.let { buckets.merge(it, s.value, Double::plus) }
            return
        }
        val e = endpoints.getOrPut((s.labels["method"] ?: "").take(20) to uri.take(200)) { Endpoint() }
        when (s.name) {
            "${HTTP}_count" -> {
                val status = s.labels["status"].orEmpty()
                e.requests += s.value
                if (status.startsWith("5")) e.errors += s.value
                sum("requests_total", s.value)
                // Always present, so that the first error is an increase and not a new series.
                sum("client_errors_total", if (status.startsWith("4")) s.value else 0.0)
                sum("server_errors_total", if (status.startsWith("5")) s.value else 0.0)
            }
            "${HTTP}_sum" -> { e.seconds += s.value; sum("request_seconds_total", s.value) }
            "${HTTP}_max" -> { e.max = maxOf(e.max, s.value); values.merge("request_seconds_max", s.value, ::maxOf) }
        }
    }

    fun toText(): String = buildString {
        values.forEach { (name, v) -> line(name, "", v) }
        buckets.forEach { (le, v) -> line("request_seconds_bucket", "le=\"${escape(le)}\"", v) }
        endpoints.forEach { (key, e) ->
            val labels = "method=\"${escape(key.first)}\",uri=\"${escape(key.second)}\""
            line("endpoint_requests_total", labels, e.requests)
            line("endpoint_errors_total", labels, e.errors)
            line("endpoint_seconds_total", labels, e.seconds)
            line("endpoint_seconds_max", labels, e.max)
        }
    }

    companion object {
        const val PREFIX = "helpdesk_app_"
        const val MAX_ENDPOINTS = 500

        /** The Micrometer metrics that are read. */
        val METRICS = setOf(
            "${HTTP}_count", "${HTTP}_sum", "${HTTP}_max", "${HTTP}_bucket",
            "process_cpu_usage", "process_start_time_seconds", "jvm_memory_used_bytes", "jvm_memory_max_bytes",
            "jvm_gc_pause_seconds_sum", "jvm_threads_live_threads",
            "hikaricp_connections_active", "hikaricp_connections_pending", "hikaricp_connections_max", "logback_events_total",
        )

        fun up(up: Boolean) = "${PREFIX}up ${if (up) 1 else 0}\n"

        private fun StringBuilder.line(name: String, labels: String, value: Double) {
            append(PREFIX).append(name)
            if (labels.isNotEmpty()) append('{').append(labels).append('}')
            append(' ').append(value).append('\n')
        }

        private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
    }
}
