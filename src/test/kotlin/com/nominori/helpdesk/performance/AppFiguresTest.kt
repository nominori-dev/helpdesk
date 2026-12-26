package com.nominori.helpdesk.performance

import com.nominori.helpdesk.performance.prometheus.AppFigures
import com.nominori.helpdesk.telemetry.live.PrometheusText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppFiguresTest {
    private fun figures(text: String) = AppFigures(PrometheusText.parse(text, Int.MAX_VALUE, AppFigures.METRICS).samples)
    private fun values(text: String) = figures(text).toText().lines().filter { it.isNotEmpty() }
        .associate { it.substringBeforeLast(' ').removePrefix("helpdesk_app_") to it.substringAfterLast(' ').toDouble() }

    @Test
    fun `adds up requests, leaves out actuator and always has error counters`() {
        val v = values(
            """
            http_server_requests_seconds_count{method="GET",status="200",uri="/a"} 7
            http_server_requests_seconds_count{method="GET",status="404",uri="/a"} 2
            http_server_requests_seconds_sum{method="GET",status="200",uri="/a"} 1.5
            http_server_requests_seconds_max{method="GET",status="200",uri="/a"} 0.4
            http_server_requests_seconds_bucket{method="GET",status="200",uri="/a",le="0.1"} 3
            http_server_requests_seconds_bucket{method="POST",status="200",uri="/b",le="0.1"} 4
            http_server_requests_seconds_count{method="GET",status="200",uri="/actuator/prometheus"} 100
            http_server_requests_seconds_bucket{method="GET",status="200",uri="/actuator/prometheus",le="0.1"} 100
            """.trimIndent(),
        )
        assertEquals(9.0, v["requests_total"])
        assertEquals(2.0, v["client_errors_total"])
        assertEquals(0.0, v["server_errors_total"])
        assertEquals(7.0, v["request_seconds_bucket{le=\"0.1\"}"])
        assertEquals(9.0, v["endpoint_requests_total{method=\"GET\",uri=\"/a\"}"])
        assertEquals(0.4, v["request_seconds_max"])
        assertFalse(v.keys.any { "actuator" in it })
    }

    @Test
    fun `skips unknown values and other memory`() {
        val v = values(
            """
            process_cpu_usage NaN
            jvm_memory_used_bytes{area="heap",id="eden"} 10
            jvm_memory_used_bytes{area="heap",id="old"} 5
            jvm_memory_used_bytes{area="nonheap",id="meta"} 99
            jvm_memory_max_bytes{area="heap",id="eden"} -1
            jvm_memory_max_bytes{area="heap",id="old"} 64
            logback_events_total{level="error"} 3
            logback_events_total{level="info"} 30
            """.trimIndent(),
        )
        assertEquals(mapOf("heap_bytes" to 15.0, "heap_limit_bytes" to 64.0, "error_logs_total" to 3.0), v)
    }

    @Test
    fun `label values are escaped and endpoints are limited`() {
        val text = figures("http_server_requests_seconds_count{method=\"GET\",status=\"200\",uri=\"/a\\\"b\\\\c\"} 1").toText()
        assertTrue("uri=\"/a\\\"b\\\\c\"" in text, text)
        assertTrue(figures((0..AppFigures.MAX_ENDPOINTS).joinToString("\n") { "http_server_requests_seconds_count{uri=\"/$it\"} 1" }).tooManyEndpoints)
    }
}
