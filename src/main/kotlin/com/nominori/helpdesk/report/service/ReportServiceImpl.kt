package com.nominori.helpdesk.report.service

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.event.ProjectDeletingEvent
import com.nominori.helpdesk.project.repository.ProjectRepository
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportAccepted
import com.nominori.helpdesk.report.dto.ReportDetailDto
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.dto.toSummaryInput
import com.nominori.helpdesk.report.dto.ReportRow
import com.nominori.helpdesk.report.dto.toDetail
import com.nominori.helpdesk.report.dto.toRow
import com.nominori.helpdesk.report.event.ReportAttachedEvent
import com.nominori.helpdesk.report.event.ReportCreatedEvent
import com.nominori.helpdesk.report.event.ReportDeletingEvent
import com.nominori.helpdesk.report.event.ReportWorkflowChangedEvent
import com.nominori.helpdesk.report.model.BugReport
import com.nominori.helpdesk.report.dto.ReportSource
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.repository.BugReportRepository
import com.nominori.helpdesk.report.repository.ReportSpecifications
import com.nominori.helpdesk.report.dto.ReportFilter
import com.nominori.helpdesk.summary.service.SummaryGenerator
import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.event.EventListener
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper

@Service
class ReportServiceImpl(
    private val reports: BugReportRepository,
    private val projects: ProjectService,
    private val projectRepo: ProjectRepository,
    private val summaries: SummaryGenerator,
    private val publisher: ApplicationEventPublisher,
    private val json: JsonMapper,
) : ReportService {

    override fun resolveTarget(keyOwner: ProjectDto, requestedName: String?): ProjectDto {
        val named = requestedName?.takeIf { it.isNotBlank() }?.let(projects::findByName)
        return when {
            named == null -> projects.default()
            keyOwner.isDefault -> named
            named.id == keyOwner.id -> named
            else -> projects.default()
        }
    }

    @Transactional
    override fun accept(keyOwner: ProjectDto, req: ReportRequest): ReportAccepted {
        val target = resolveTarget(keyOwner, req.projectName)
        val report = BugReport(
            project = projectRepo.getReferenceById(target.id),
            originalProjectName = req.projectName?.trim(),
            title = req.title.clean().trim(),
            description = req.description?.clean(),
            severity = req.severity,
            appVersion = req.appVersion?.clean(),
            os = req.os?.clean(),
            stackTrace = req.stackTrace?.clean(),
            reproSteps = req.reproSteps?.clean(),
            metadata = req.metadata?.takeIf { it.isNotEmpty() }?.let(json::writeValueAsString)?.clean(),
            status = if (target.isDefault) ReportStatus.MANUAL else ReportStatus.NEW,
        )
        report.summaryMarkdown = summaries.generate(report.toSummaryInput())
        reports.save(report)
        publisher.publishEvent(ReportCreatedEvent(report.id!!))
        if (!target.isDefault) publisher.publishEvent(ReportAttachedEvent(report.id!!))
        return ReportAccepted(report.id!!, target.name, report.status)
    }

    @Transactional
    override fun createManual(req: CreateIssueRequest, agent: String?, plugin: String?): ReportAccepted {
        val title = req.title.clean().trim()
        require(title.isNotEmpty()) { "Title is required" }
        require(title.length <= 300) { "Title is too long (max 300)" }
        val target = projectRepo.findById(req.projectId).orElseThrow { IllegalArgumentException("Choose a project") }
        val run = req.runPipeline && !target.isDefault
        val report = BugReport(
            project = target,
            title = title,
            description = req.description?.trim()?.ifEmpty { null },
            severity = req.severity,
            appVersion = req.appVersion?.trim()?.ifEmpty { null },
            os = req.os?.trim()?.ifEmpty { null },
            reproSteps = req.reproSteps?.trim()?.ifEmpty { null },
            status = if (run) ReportStatus.NEW else ReportStatus.MANUAL,
            source = when {
                agent != null -> ReportSource.AGENT
                plugin != null -> ReportSource.PLUGIN
                else -> ReportSource.MANUAL
            },
            createdByAgent = (agent ?: plugin)?.take(250),
        )
        report.summaryMarkdown = summaries.generate(report.toSummaryInput())
        reports.save(report)
        publisher.publishEvent(ReportCreatedEvent(report.id!!))
        if (run) publisher.publishEvent(ReportAttachedEvent(report.id!!))
        return ReportAccepted(report.id!!, target.name, report.status)
    }

    @Transactional(readOnly = true)
    override fun recent(limit: Int): List<ReportRow> =
        reports.findRecent(PageRequest.of(0, limit)).map { it.toRow() }

    @Transactional(readOnly = true)
    override fun board(projectId: Long?, limit: Int): List<ReportRow> =
        (if (projectId == null) reports.findRecent(PageRequest.of(0, limit))
        else reports.findRecentByProject(projectId, PageRequest.of(0, limit))).map { it.toRow() }

    @Transactional(readOnly = true)
    override fun search(filter: ReportFilter, pageable: Pageable): Page<ReportRow> {
        val orders = pageable.sort.map { order ->
            require(order.property in ReportService.SORTABLE) {
                "Cannot sort by '${order.property}'; allowed: ${ReportService.SORTABLE.joinToString()}"
            }
            if (order.property == "project") order.withProperty("project.name") else order
        }.toList()
        // newest first by default; id breaks ties so pages are stable
        val sort = Sort.by(orders.ifEmpty { listOf(Sort.Order.desc("receivedAt")) })
            .let { if (orders.any { it.property == "id" }) it else it.and(Sort.by(Sort.Order.desc("id"))) }
        val page = PageRequest.of(pageable.pageNumber, pageable.pageSize, sort)
        return reports.findAll(ReportSpecifications.matching(filter), page).map { it.toRow() }
    }

    @Transactional(readOnly = true)
    override fun detail(id: Long): ReportDetailDto? = reports.findWithProject(id)?.toDetail()

    @Transactional
    override fun assign(reportId: Long, projectId: Long) {
        val report = reports.findWithProject(reportId) ?: throw NoSuchElementException("Report not found")
        val target = projectRepo.findById(projectId).orElseThrow { IllegalArgumentException("Project not found") }
        report.project = target
        report.status = if (target.isDefault) ReportStatus.MANUAL else ReportStatus.NEW
        if (!target.isDefault) publisher.publishEvent(ReportAttachedEvent(reportId))
    }

    @Transactional
    override fun moveToWorkflow(reportId: Long, status: WorkflowStatus) {
        val report = reports.findById(reportId).orElseThrow { NoSuchElementException("Report not found") }
        val from = report.workflowStatus
        if (from == status) return
        report.workflowStatus = status
        publisher.publishEvent(ReportWorkflowChangedEvent(reportId, from, status))
    }

    @Transactional
    override fun delete(reportId: Long) {
        if (!reports.existsById(reportId)) throw NoSuchElementException("Report not found")
        publisher.publishEvent(ReportDeletingEvent(reportId))
        reports.deleteById(reportId)
    }

    /** Project deletion moves its reports to the Default project for manual handling. */
    @EventListener
    @Transactional
    fun onProjectDeleting(event: ProjectDeletingEvent) {
        val from = projectRepo.findById(event.projectId).orElse(null) ?: return
        val default = projectRepo.findByIsDefaultTrue() ?: error("Default project missing")
        reports.moveAll(from, default, ReportStatus.MANUAL)
    }

    /** NUL bytes are valid JSON but break some databases and downstream APIs; drop them. */
    private fun String.clean(): String = replace("\u0000", "")

    override fun updateStatus(reportId: Long, status: ReportStatus) {
        reports.updateStatus(reportId, status)
    }

    // --- Pipeline execution (ADR-0003) -------------------------------------------------------------------------

    @Transactional(readOnly = true)
    override fun idsWithStatus(statuses: Set<ReportStatus>): List<Long> =
        if (statuses.isEmpty()) emptyList() else reports.findIdsByStatusIn(statuses)
}
