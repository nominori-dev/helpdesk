package com.nominori.helpdesk.issuesync.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.issuesync.dto.IssueLinkDto
import com.nominori.helpdesk.issuesync.dto.WebhookInfoDto
import com.nominori.helpdesk.issuesync.dto.WebhookOutcome
import com.nominori.helpdesk.issuesync.tracker.Headers

/** Two-way status sync between reports and the external issues created for them (ADR-0006). */
interface IssueSyncService {
    fun links(reportId: Long): List<IssueLinkDto>

    /** Authenticates and applies one webhook delivery for connection [connectionId]. */
    fun handleWebhook(connectionId: Long, headers: Headers, body: ByteArray): WebhookOutcome

    fun webhookInfo(connectionId: Long): WebhookInfoDto

    /**
     * Registers the webhook on [project] through the tracker's API. Reuses the connection's webhook secret, or
     * generates and stores one when none is set (which turns status sync on).
     */
    fun registerWebhook(connectionId: Long, project: String): ActionResult

    /** Clears the webhook secret: deliveries are refused and report changes are no longer pushed. */
    fun disable(connectionId: Long)
}
