package com.nominori.helpdesk.report.dto

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.dto.toDto
import com.nominori.helpdesk.report.model.BugReport
import com.nominori.helpdesk.report.model.ReportSource
import com.nominori.helpdesk.report.model.ReportStatus
import com.nominori.helpdesk.report.model.Severity
import com.nominori.helpdesk.report.model.WorkflowStatus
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

data class ReportAccepted(val id: Long, val project: String, val status: ReportStatus)

data class ReportRow(
    val id: Long, val title: String, val project: String, val projectId: Long,
    val severity: Severity, val status: ReportStatus, val workflowStatus: WorkflowStatus,
    val source: ReportSource, val receivedAt: Instant,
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
)

fun BugReport.toRow() = ReportRow(
    id!!, title, project.name, project.id!!, severity, status, workflowStatus, source, receivedAt,
)

fun BugReport.toDetail() = ReportDetailDto(
    id!!, project.toDto(), originalProjectName, receivedAt, title, description, severity, appVersion, os,
    stackTrace, reproSteps, metadata, status, workflowStatus, source, summaryMarkdown,
)
