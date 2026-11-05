package com.nominori.helpdesk.report

import com.nominori.helpdesk.pipeline.StepExecution
import com.nominori.helpdesk.pipeline.StepExecutionRepository
import com.nominori.helpdesk.project.Project
import com.nominori.helpdesk.project.ProjectRepository
import com.nominori.helpdesk.project.ProjectService
import com.nominori.helpdesk.summary.MarkdownSummaryGenerator
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper
import java.time.Instant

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

data class ReportAccepted(val id: Long, val project: String, val status: ReportStatus)

/** Published after a report has been attached to a project; triggers the project's pipeline. */
data class ReportAttachedEvent(val reportId: Long)

data class ReportRow(
    val id: Long, val title: String, val project: String, val projectId: Long,
    val severity: Severity, val status: ReportStatus, val receivedAt: Instant,
)

data class ReportDetail(val report: BugReport, val executions: List<StepExecution>)

@Service
class ReportService(
    private val reports: BugReportRepository,
    private val executions: StepExecutionRepository,
    private val projects: ProjectService,
    private val projectRepo: ProjectRepository,
    private val summaries: MarkdownSummaryGenerator,
    private val publisher: ApplicationEventPublisher,
    private val json: JsonMapper,
) {

    /**
     * Routing rules:
     *  - a project key delivers to its own project when the payload name matches it, otherwise to Default;
     *  - the Default project's key may deliver to any existing project by name, otherwise to Default.
     */
    fun resolveTarget(keyOwner: Project, requestedName: String?): Project {
        val named = requestedName?.takeIf { it.isNotBlank() }?.let(projects::findByName)
        return when {
            named == null -> projects.default()
            keyOwner.isDefault -> named
            named.id == keyOwner.id -> named
            else -> projects.default()
        }
    }

    @Transactional
    fun accept(keyOwner: Project, req: ReportRequest): ReportAccepted {
        val target = resolveTarget(keyOwner, req.projectName)
        val report = BugReport(
            project = target,
            originalProjectName = req.projectName?.trim(),
            title = req.title.trim(),
            description = req.description,
            severity = req.severity,
            appVersion = req.appVersion,
            os = req.os,
            stackTrace = req.stackTrace,
            reproSteps = req.reproSteps,
            metadata = req.metadata?.takeIf { it.isNotEmpty() }?.let(json::writeValueAsString),
            status = if (target.isDefault) ReportStatus.MANUAL else ReportStatus.NEW,
        )
        report.summaryMarkdown = summaries.generate(report)
        reports.save(report)
        if (!target.isDefault) publisher.publishEvent(ReportAttachedEvent(report.id!!))
        return ReportAccepted(report.id!!, target.name, report.status)
    }

    @Transactional(readOnly = true)
    fun recent(limit: Int = 500): List<ReportRow> = reports.findRecent(PageRequest.of(0, limit)).map {
        ReportRow(it.id!!, it.title, it.project.name, it.project.id!!, it.severity, it.status, it.receivedAt)
    }

    @Transactional(readOnly = true)
    fun detail(id: Long): ReportDetail? = reports.findWithProject(id)?.let {
        ReportDetail(it, executions.findByReportIdOrderByStartedAtAsc(id))
    }

    /** Manual triage: attach a report (typically from Default) to a project and fire its pipeline. */
    @Transactional
    fun assign(reportId: Long, projectId: Long) {
        val report = reports.findWithProject(reportId) ?: error("Report not found")
        val target = projectRepo.findById(projectId).orElseThrow()
        report.project = target
        report.status = if (target.isDefault) ReportStatus.MANUAL else ReportStatus.NEW
        if (!target.isDefault) publisher.publishEvent(ReportAttachedEvent(reportId))
    }

    @Transactional
    fun delete(reportId: Long) {
        executions.deleteAll(executions.findByReportIdOrderByStartedAtAsc(reportId))
        reports.deleteById(reportId)
    }
}
