package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.pipeline.dto.PipelineProgressDto
import com.nominori.helpdesk.pipeline.dto.ProgressKind
import com.nominori.helpdesk.report.dto.ReportStatus
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PipelineProgressBroadcasterTest {
    private val broadcaster = PipelineProgressBroadcaster()

    @AfterTest
    fun close() = broadcaster.destroy()

    private fun event(reportId: Long) = PipelineProgressDto(ProgressKind.RUN_FINISHED, reportId, ReportStatus.DONE)

    private fun awaitSize(list: List<*>, size: Int) {
        repeat(100) { if (list.size >= size) return; Thread.sleep(10) }
    }

    @Test
    fun `filters by report and unsubscribes on close`() {
        val all = CopyOnWriteArrayList<Long>()
        val one = CopyOnWriteArrayList<Long>()
        broadcaster.subscribe(null) { all += it.reportId }
        val sub = broadcaster.subscribe(2) { one += it.reportId }
        broadcaster.publish(event(1))
        broadcaster.publish(event(2))
        awaitSize(all, 2)
        assertEquals(listOf(1L, 2L), all)
        assertEquals(listOf(2L), one)

        sub.close()
        assertEquals(1, broadcaster.subscriberCount())
    }

    @Test
    fun `a failing subscriber (client gone) is dropped and does not affect others`() {
        val ok = CopyOnWriteArrayList<Long>()
        broadcaster.subscribe(null) { throw java.io.IOException("Broken pipe") }
        broadcaster.subscribe(null) { ok += it.reportId }
        broadcaster.publish(event(7))
        awaitSize(ok, 1)
        assertEquals(listOf(7L), ok)
        repeat(100) { if (broadcaster.subscriberCount() == 1) return@repeat; Thread.sleep(10) }
        assertEquals(1, broadcaster.subscriberCount())
    }

    @Test
    fun `backoff grows exponentially up to the cap`() {
        val retry = PipelineProperties.Retry(maxAttempts = 5, initialBackoff = Duration.ofSeconds(1), multiplier = 2.0, maxBackoff = Duration.ofSeconds(5))
        assertEquals(listOf(1000L, 2000L, 4000L, 5000L), (1..4).map { retry.backoff(it).toMillis() })
    }
}
