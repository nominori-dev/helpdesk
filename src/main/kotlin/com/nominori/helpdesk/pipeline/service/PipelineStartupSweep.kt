package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.event.ReportAttachedEvent
import com.nominori.helpdesk.report.service.ReportService
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.modulith.events.core.EventPublicationRegistry
import org.springframework.stereotype.Component

/**
 * Makes sure no report stays NEW/PROCESSING forever (ADR-0003).
 *
 * Work whose event publication is still incomplete is re-submitted by the registry on restart. This sweep covers the
 * rest: reports left unfinished without a pending publication (e.g. from before the registry existed, or a run that
 * died after its publication was completed). Those get a new durable run request; idempotent steps make an
 * accidental second run harmless.
 */
@Component
class PipelineStartupSweep(
    private val reports: ReportService,
    private val registry: EventPublicationRegistry,
    private val pipeline: PipelineService,
    private val props: PipelineProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    fun onReady() {
        if (props.startupSweep) sweep()
    }

    /** Re-queues unfinished reports that have no pending pipeline event; returns their ids. */
    fun sweep(): List<Long> {
        // Statuses first, then pending events: a report and its event are committed together, so nothing new is missed.
        val unfinished = reports.idsWithStatus(setOf(ReportStatus.NEW, ReportStatus.PROCESSING))
        if (unfinished.isEmpty()) return emptyList()
        val pending = registry.findIncompletePublications().mapNotNullTo(HashSet()) {
            when (val event = it.event) {
                is ReportAttachedEvent -> event.reportId
                is PipelineRunRequestedEvent -> event.reportId
                else -> null
            }
        }
        val stale = unfinished.filterNot { it in pending }
        if (stale.isNotEmpty()) {
            log.warn("Re-queuing {} report(s) left unfinished by an earlier run: {}", stale.size, stale)
            stale.forEach(pipeline::rerun)
        }
        return stale
    }
}
