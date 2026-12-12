package com.nominori.helpdesk.issuesync.tracker

import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.issuesync.model.ExternalState
import com.nominori.helpdesk.report.dto.WorkflowStatus
import java.security.MessageDigest

/** An issue's state as reported by a webhook. [projects] are the names the tracker knows the project by. */
data class IssueStateChange(
    val projects: Set<String>,
    val number: Long,
    val state: ExternalState,
    /** Board column the report moves to. */
    val workflow: WorkflowStatus,
)

/** Request headers, looked up case-insensitively. */
fun interface Headers {
    operator fun get(name: String): String?
}

/**
 * Talks to one kind of issue tracker for the status sync (ADR-0006): authenticates and reads its webhooks, changes
 * issue state and registers webhooks. [connection] holds the connection's decrypted values.
 */
interface IssueTracker {
    val type: ConnectionType

    /** True when the delivery carries proof of [secret]. Must compare in constant time. */
    fun verify(headers: Headers, body: ByteArray, secret: String): Boolean

    /** The state change in a verified delivery, or null when the delivery is not about an issue opening/closing. */
    fun parse(headers: Headers, body: ByteArray): IssueStateChange?

    /** Opens or closes the issue to match [target]. */
    fun setState(connection: Map<String, String>, project: String, number: Long, target: WorkflowStatus)

    /** Creates a webhook on [project] that delivers issue events to [url], signed with [secret]. */
    fun registerHook(connection: Map<String, String>, project: String, url: String, secret: String)
}

/** Constant-time comparison of two strings. */
internal fun secureEquals(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

/** Closed for RESOLVED and CLOSED; open for the other columns. */
fun WorkflowStatus.externalState() =
    if (this == WorkflowStatus.RESOLVED || this == WorkflowStatus.CLOSED) ExternalState.CLOSED else ExternalState.OPEN
