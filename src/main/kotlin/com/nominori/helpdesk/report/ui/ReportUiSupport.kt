package com.nominori.helpdesk.report.ui

import com.nominori.helpdesk.report.model.ReportStatus
import com.nominori.helpdesk.report.model.Severity
import com.nominori.helpdesk.report.model.WorkflowStatus
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

internal fun statusTheme(s: ReportStatus) = when (s) {
    ReportStatus.NEW -> "contrast"
    ReportStatus.PROCESSING -> ""
    ReportStatus.DONE -> "success"
    ReportStatus.FAILED -> "error"
    ReportStatus.MANUAL -> "warning"
}

internal fun severityTheme(s: Severity) = when (s) {
    Severity.LOW -> "contrast"
    Severity.MEDIUM -> ""
    Severity.HIGH -> "warning"
    Severity.CRITICAL -> "error primary"
}

internal fun workflowTheme(s: WorkflowStatus) = when (s) {
    WorkflowStatus.OPEN -> "contrast"
    WorkflowStatus.IN_PROGRESS -> ""
    WorkflowStatus.RESOLVED -> "success"
    WorkflowStatus.CLOSED -> "contrast"
}

internal fun workflowColor(s: WorkflowStatus) = when (s) {
    WorkflowStatus.OPEN -> "#1a6dff"
    WorkflowStatus.IN_PROGRESS -> "#ff8a00"
    WorkflowStatus.RESOLVED -> "#1fb36b"
    WorkflowStatus.CLOSED -> "#8c96a3"
}
