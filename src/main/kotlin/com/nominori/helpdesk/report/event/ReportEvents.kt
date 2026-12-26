package com.nominori.helpdesk.report.event

import com.nominori.helpdesk.report.dto.WorkflowStatus

/** Published inside the transaction that stores a new report, whatever its source (durable; plugins subscribe to it). */
data class ReportCreatedEvent(val reportId: Long)

/** Published after a report has been attached to a project; triggers the project's pipeline. */
data class ReportAttachedEvent(val reportId: Long)

/** Published (synchronously, inside the transaction) just before a report is deleted. */
data class ReportDeletingEvent(val reportId: Long)

/**
 * Published inside the transaction when a report's workflow status changes (durable, ADR-0003), so the issue sync
 * slice can update linked external issues (ADR-0006).
 */
data class ReportWorkflowChangedEvent(
    val reportId: Long,
    val from: WorkflowStatus,
    val to: WorkflowStatus,
)
