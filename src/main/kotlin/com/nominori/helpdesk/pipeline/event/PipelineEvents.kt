package com.nominori.helpdesk.pipeline.event

import com.nominori.helpdesk.connection.model.ConnectionType

/**
 * Published (synchronously, outside a transaction) when a pipeline step created an issue in an external tracker.
 * The issue sync slice records it so status changes can flow both ways (ADR-0006).
 */
data class IssueLinkedEvent(
    val reportId: Long,
    val connectionId: Long,
    val provider: ConnectionType,
    val project: String,
    val number: Long,
    val url: String?,
)
