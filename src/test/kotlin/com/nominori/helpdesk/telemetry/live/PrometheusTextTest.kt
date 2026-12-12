package com.nominori.helpdesk.telemetry.live

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PrometheusTextTest {
    @Test
    fun `parses types, labels with escapes, special values and timestamps`() {
        val parsed = PrometheusText.parse(
            """
            # HELP jvm_memory_used_bytes The amount of used memory
            # TYPE jvm_memory_used_bytes gauge
            jvm_memory_used_bytes{area="heap",id="G1 Eden Space",} 1.2582912E7
            # TYPE http_server_requests_seconds histogram
            http_server_requests_seconds_bucket{le="+Inf",uri="/a\"b\\c",} 3.0 1700000000000
            process_uptime_seconds 12.5
            weird_metric NaN
            broken{unterminated="x 1
            """.trimIndent()
        )
        assertEquals("gauge", parsed.types["jvm_memory_used_bytes"])
        assertEquals("histogram", parsed.types["http_server_requests_seconds"])
        assertEquals(4, parsed.samples.size)
        val heap = parsed.samples[0]
        assertEquals(mapOf("area" to "heap", "id" to "G1 Eden Space"), heap.labels)
        assertEquals(1.2582912E7, heap.value)
        val bucket = parsed.samples[1]
        assertEquals("/a\"b\\c", bucket.labels["uri"])
        assertEquals("+Inf", bucket.labels["le"])
        assertEquals(3.0, bucket.value)
        assertEquals(12.5, parsed.samples[2].value)
        assertTrue(parsed.samples[3].value.isNaN())
        assertNull(PrometheusText.parseSample("{x=\"y\"} 1"))
    }
}
