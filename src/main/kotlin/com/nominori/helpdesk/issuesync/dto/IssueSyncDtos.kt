package com.nominori.helpdesk.issuesync.dto

import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.issuesync.model.ExternalState
import com.nominori.helpdesk.issuesync.model.IssueLink
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

/** An external issue linked to a report. */
data class IssueLinkDto(
    val id: Long,
    val connectionId: Long,
    val provider: ConnectionType,
    val project: String,
    val number: Long,
    val url: String?,
    /** Last known state; null when unknown (no webhook seen yet). */
    val state: ExternalState?,
    val updatedAt: Instant,
)

fun IssueLink.toDto() =
    IssueLinkDto(id!!, connectionId, provider, externalProject, externalNumber, url, externalState, updatedAt)

/** Status sync setup of one connection. */
data class WebhookInfoDto(
    /** The connection type supports status sync. */
    val supported: Boolean,
    /** A webhook secret is set, so status changes are synced both ways. */
    val enabled: Boolean,
    /** Where the tracker must deliver webhooks; null until `helpdesk.public-url` is configured. */
    val url: String?,
)

/** Registers the webhook on a repository (GitHub `owner/name`) or project (GitLab id or `group/project`). */
data class WebhookRegisterRequest(@field:NotBlank @field:Size(max = 255) val project: String?)

/** Result of a webhook delivery. */
enum class WebhookOutcome { UNKNOWN, UNAUTHORIZED, IGNORED, APPLIED }
