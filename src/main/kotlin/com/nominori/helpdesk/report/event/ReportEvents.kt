package com.nominori.helpdesk.report.event

/** Published after a report has been attached to a project; triggers the project's pipeline. */
data class ReportAttachedEvent(val reportId: Long)

/** Published (synchronously, inside the transaction) just before a report is deleted. */
data class ReportDeletingEvent(val reportId: Long)
