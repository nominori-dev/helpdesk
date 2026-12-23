package com.nominori.helpdesk.mcp.dto

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.report.dto.ReportDetailDto
import com.nominori.helpdesk.report.dto.ReportSource
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.Severity
import com.nominori.helpdesk.report.dto.WorkflowStatus
import java.time.Instant

/**
 * A bug report as agents get it. Without the markdown summary, which repeats the other fields, and with long fields
 * cut so that every report fits into one tool result.
 */
data class AgentReportDto(
    val id: Long,
    val project: ProjectDto,
    val originalProjectName: String?,
    val receivedAt: Instant,
    val title: String,
    val description: String?,
    val severity: Severity,
    val appVersion: String?,
    val os: String?,
    val stackTrace: String?,
    val reproSteps: String?,
    val metadata: String?,
    val status: ReportStatus,
    val workflowStatus: WorkflowStatus,
    val source: ReportSource,
    val createdByAgent: String?,
)

fun ReportDetailDto.toAgentReport() = AgentReportDto(
    id, project, originalProjectName, receivedAt, title, description?.cutMiddle(10_000), severity, appVersion, os,
    stackTrace?.cutMiddle(20_000), reproSteps?.cutMiddle(6_000), metadata?.cutMiddle(6_000), status, workflowStatus,
    source, createdByAgent,
)

/** At most about [max] characters: the start and the end (where a stack trace names its root cause) with a marker between. */
fun String.cutMiddle(max: Int): String {
    if (length <= max) return this
    val tail = max / 3
    val head = max - tail
    return take(head) + "\n…[${length - max} characters cut]…\n" + takeLast(tail)
}
