package com.nominori.helpdesk.report.dto

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.dto.toDto
import com.nominori.helpdesk.report.model.BugReport
import com.nominori.helpdesk.summary.dto.SummaryInput
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

/** Body of `POST /api/v1/reports`. */
data class ReportRequest(
    @field:Size(max = 150) val projectName: String? = null,
    @field:NotBlank @field:Size(max = 300) val title: String,
    @field:Size(max = 20_000) val description: String? = null,
    val severity: Severity = Severity.MEDIUM,
    @field:Size(max = 100) val appVersion: String? = null,
    @field:Size(max = 150) val os: String? = null,
    @field:Size(max = 100_000) val stackTrace: String? = null,
    @field:Size(max = 20_000) val reproSteps: String? = null,
    @field:Size(max = 100) val metadata: Map<String, Any?>? = null,
)

/** An issue entered by a person in the web UI. */
data class CreateIssueRequest(
    val projectId: Long,
    @field:NotBlank @field:Size(max = 300) val title: String,
    @field:Size(max = 20_000) val description: String? = null,
    val severity: Severity = Severity.MEDIUM,
    @field:Size(max = 100) val appVersion: String? = null,
    @field:Size(max = 150) val os: String? = null,
    @field:Size(max = 20_000) val reproSteps: String? = null,
    /** Run the target project's pipeline (creates GitHub/GitLab issues etc.). Ignored for the Default project. */
    val runPipeline: Boolean = false,
)

/** Filters of the paged report list; null means "any". [q] searches title and description (case-insensitive). */
data class ReportFilter(
    val projectId: Long? = null,
    /** Only reports of these projects (agents restricted to some projects); null means any. */
    val projectIds: Set<Long>? = null,
    val status: ReportStatus? = null,
    val workflowStatus: WorkflowStatus? = null,
    val severity: Severity? = null,
    val q: String? = null,
)

data class ReportAccepted(val id: Long, val project: String, val status: ReportStatus)

data class ReportRow(
    val id: Long, val title: String, val project: String, val projectId: Long,
    val severity: Severity, val status: ReportStatus, val workflowStatus: WorkflowStatus,
    val source: ReportSource, val receivedAt: Instant,
    /** The AI agent (with its user) or plugin that created the report; null unless [source] is AGENT or PLUGIN. */
    val createdByAgent: String? = null,
)

data class ReportDetailDto(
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
    val summaryMarkdown: String?,
    /** The AI agent (with its user) or plugin that created the report; null unless [source] is AGENT or PLUGIN. */
    val createdByAgent: String? = null,
)

fun BugReport.toRow() = ReportRow(
    id!!, title, project.name, project.id!!, severity, status, workflowStatus, source, receivedAt, createdByAgent,
)

fun BugReport.toDetail() = ReportDetailDto(
    id!!, project.toDto(), originalProjectName, receivedAt, title, description, severity, appVersion, os,
    stackTrace, reproSteps, metadata, status, workflowStatus, source, summaryMarkdown, createdByAgent,
)

fun BugReport.toSummaryInput() = SummaryInput(
    title, severity.name, appVersion, os, receivedAt, description, reproSteps, stackTrace, metadata,
)
