package com.nominori.helpdesk.issuesync.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.provider.WEBHOOK_SECRET
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.issuesync.dto.IssueLinkDto
import com.nominori.helpdesk.issuesync.dto.WebhookInfoDto
import com.nominori.helpdesk.issuesync.dto.WebhookOutcome
import com.nominori.helpdesk.issuesync.dto.toDto
import com.nominori.helpdesk.issuesync.model.IssueLink
import com.nominori.helpdesk.issuesync.repository.IssueLinkRepository
import com.nominori.helpdesk.issuesync.tracker.Headers
import com.nominori.helpdesk.issuesync.tracker.IssueTracker
import com.nominori.helpdesk.issuesync.tracker.externalState
import com.nominori.helpdesk.pipeline.event.IssueLinkedEvent
import com.nominori.helpdesk.report.event.ReportWorkflowChangedEvent
import com.nominori.helpdesk.report.service.ReportService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.event.EventListener
import org.springframework.modulith.events.ApplicationModuleListener
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClientResponseException
import java.security.SecureRandom
import java.time.Instant
import java.util.HexFormat

/**
 * Loop safety: a webhook first records the new external state on the link, then moves the report; the resulting
 * [ReportWorkflowChangedEvent] skips every link already in the wanted state, so the change is never sent back to
 * where it came from. Deliveries that our own updates trigger find the report already in a matching column.
 */
@Service
class IssueSyncServiceImpl(
    private val links: IssueLinkRepository,
    private val connections: ConnectionService,
    private val reports: ReportService,
    trackers: List<IssueTracker>,
    @Value("\${helpdesk.public-url:}") private val publicUrl: String,
) : IssueSyncService {
    private val log = LoggerFactory.getLogger(javaClass)
    private val trackerByType = trackers.associateBy { it.type }
    private val random = SecureRandom()

    @Transactional(readOnly = true)
    override fun links(reportId: Long): List<IssueLinkDto> = links.findByReportIdOrderByIdAsc(reportId).map { it.toDto() }

    /** Records an issue a pipeline step created (the pipeline runs without a transaction, so this is synchronous). */
    @EventListener
    @Transactional
    fun onIssueLinked(e: IssueLinkedEvent) {
        val existing = links.findByConnectionIdAndExternalProjectAndExternalNumber(e.connectionId, e.project, e.number)
        if (existing != null) return
        links.save(IssueLink(e.reportId, e.connectionId, e.provider, e.project, e.number, e.url))
    }

    @Transactional
    override fun handleWebhook(connectionId: Long, headers: Headers, body: ByteArray): WebhookOutcome {
        val tracker = connections.typeOf(connectionId)?.let { trackerByType[it] } ?: return WebhookOutcome.UNKNOWN
        val secret = connections.resolve(connectionId)[WEBHOOK_SECRET].orEmpty()
        if (secret.isBlank()) return WebhookOutcome.UNKNOWN
        if (!tracker.verify(headers, body, secret)) return WebhookOutcome.UNAUTHORIZED
        val change = runCatching { tracker.parse(headers, body) }.getOrNull() ?: return WebhookOutcome.IGNORED

        val matching = links.findByConnectionIdAndExternalNumber(connectionId, change.number)
            .filter { link -> change.projects.any { it.equals(link.externalProject, ignoreCase = true) } }
        if (matching.isEmpty()) return WebhookOutcome.IGNORED
        val now = Instant.now()
        matching.forEach {
            it.externalState = change.state
            it.updatedAt = now
        }
        for (reportId in matching.map { it.reportId }.distinct()) {
            val current = reports.detail(reportId)?.workflowStatus ?: continue
            if (current.externalState() == change.state) continue
            reports.moveToWorkflow(reportId, change.workflow)
        }
        return WebhookOutcome.APPLIED
    }

    /** Pushes a board move to every linked issue that is not already in the wanted state. */
    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    fun onWorkflowChanged(e: ReportWorkflowChangedEvent) {
        val wanted = e.to.externalState()
        for (link in links.findByReportIdOrderByIdAsc(e.reportId)) {
            if (link.externalState == wanted) continue
            // Unknown state and no open/closed change (e.g. OPEN -> IN_PROGRESS): nothing to tell the tracker.
            if (link.externalState == null && e.from.externalState() == wanted) continue
            val tracker = trackerByType[link.provider] ?: continue
            val values = runCatching { connections.resolve(link.connectionId) }.getOrNull() ?: continue
            if (values[WEBHOOK_SECRET].isNullOrBlank()) continue
            try {
                tracker.setState(values, link.externalProject, link.externalNumber, e.to)
                link.externalState = wanted
                link.updatedAt = Instant.now()
                links.save(link)
            } catch (ex: Exception) {
                // the message may echo remote response bodies; keep it short
                log.warn(
                    "Could not set {} issue {}#{} (report {}) to {}: {}",
                    link.provider, link.externalProject, link.externalNumber, e.reportId, wanted, describe(ex),
                )
            }
        }
    }

    @Transactional(readOnly = true)
    override fun webhookInfo(connectionId: Long): WebhookInfoDto {
        val type = connections.typeOf(connectionId) ?: throw NoSuchElementException("Connection not found")
        val supported = type in trackerByType
        val enabled = supported && !connections.resolve(connectionId)[WEBHOOK_SECRET].isNullOrBlank()
        return WebhookInfoDto(supported, enabled, hookUrl(connectionId))
    }

    @Transactional
    override fun registerWebhook(connectionId: Long, project: String): ActionResult {
        val type = connections.typeOf(connectionId) ?: throw NoSuchElementException("Connection not found")
        val tracker = trackerByType[type]
            ?: return ActionResult(false, "Status sync is not available for ${type.label} connections")
        val url = hookUrl(connectionId)
            ?: return ActionResult(false, "Set helpdesk.public-url (HELPDESK_PUBLIC_URL) to the public API address first")
        val values = connections.resolve(connectionId)
        val stored = values[WEBHOOK_SECRET].orEmpty()
        val secret = stored.ifBlank { HexFormat.of().formatHex(ByteArray(32).also(random::nextBytes)) }
        return try {
            tracker.registerHook(values, project.trim(), url, secret)
            if (stored.isBlank()) connections.setSecret(connectionId, WEBHOOK_SECRET, secret)
            ActionResult(true, "Webhook registered on ${project.trim()}")
        } catch (ex: Exception) {
            ActionResult(false, describe(ex))
        }
    }

    @Transactional
    override fun disable(connectionId: Long) {
        connections.typeOf(connectionId) ?: throw NoSuchElementException("Connection not found")
        connections.setSecret(connectionId, WEBHOOK_SECRET, null)
    }

    private fun hookUrl(connectionId: Long): String? =
        publicUrl.trim().trimEnd('/').ifBlank { null }?.let { "$it/api/v1/hooks/$connectionId" }

    private fun describe(ex: Exception): String = when (ex) {
        is RestClientResponseException -> "HTTP ${ex.statusCode.value()}: ${ex.responseBodyAsString.take(300)}"
        is ResourceAccessException -> "Connection error: ${ex.message?.take(300)}"
        else -> "${ex.javaClass.simpleName}: ${ex.message?.take(300)}"
    }
}
