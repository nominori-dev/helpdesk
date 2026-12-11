package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.pipeline.dto.PipelineProgressDto
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.stereotype.Component
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * In-memory fan-out of progress events to subscribers (SSE clients of this instance).
 *
 * Delivery runs on one dedicated thread with a bounded queue, so a slow client never blocks a pipeline run;
 * when the queue is full, events are dropped (progress is best effort, the report status is the source of truth).
 */
@Component
class PipelineProgressBroadcaster : PipelineProgressService, DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)

    private class Subscriber(val reportId: Long?, val listener: (PipelineProgressDto) -> Unit)

    private val subscribers = ConcurrentHashMap.newKeySet<Subscriber>()

    private val delivery = ThreadPoolExecutor(
        1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(1000),
        { r -> Thread(r, "pipeline-progress").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardPolicy(),
    )

    override fun subscribe(reportId: Long?, listener: (PipelineProgressDto) -> Unit): AutoCloseable {
        val subscriber = Subscriber(reportId, listener)
        subscribers += subscriber
        return AutoCloseable { subscribers -= subscriber }
    }

    /** Number of live subscribers (for monitoring and tests). */
    fun subscriberCount(): Int = subscribers.size

    fun publish(event: PipelineProgressDto) {
        if (subscribers.isEmpty()) return
        delivery.execute {
            for (s in subscribers) {
                if (s.reportId != null && s.reportId != event.reportId) continue
                try {
                    s.listener(event)
                } catch (e: Exception) {
                    // typically a client that went away; never log the event payload
                    log.debug("Dropping progress subscriber: {}", e.javaClass.simpleName)
                    subscribers -= s
                }
            }
        }
    }

    override fun destroy() {
        subscribers.clear()
        delivery.shutdownNow()
    }
}
