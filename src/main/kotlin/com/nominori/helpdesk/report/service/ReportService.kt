package com.nominori.helpdesk.report.service

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportAccepted
import com.nominori.helpdesk.report.dto.ReportDetailDto
import com.nominori.helpdesk.report.dto.ReportFilter
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.dto.ReportRow
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.WorkflowStatus
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface ReportService {
    /**
     * Routing rules:
     *  - a project key delivers to its own project when the payload name matches it, otherwise to Default;
     *  - the Default project's key may deliver to any existing project by name, otherwise to Default.
     */
    fun resolveTarget(keyOwner: ProjectDto, requestedName: String?): ProjectDto

    /** Ingest from the public API. */
    fun accept(keyOwner: ProjectDto, req: ReportRequest): ReportAccepted

    /**
     * Manually entered issue: by a person in the web UI, or by an AI agent over MCP when [agent] names it
     * (with its user, e.g. "Claude Code (alice)"), or by the plugin named [plugin].
     */
    fun createManual(req: CreateIssueRequest, agent: String? = null, plugin: String? = null): ReportAccepted

    fun recent(limit: Int = 500): List<ReportRow>

    /** Reports of one project, or of all projects when [projectId] is null (used by the kanban board). */
    fun board(projectId: Long?, limit: Int = 500): List<ReportRow>

    /**
     * Paged, filtered list. Sortable by [SORTABLE] properties (default: newest first); `project` sorts by project
     * name, `severity`/`status`/`workflowStatus` sort by their name. Unknown sort properties throw
     * IllegalArgumentException.
     */
    fun search(filter: ReportFilter, pageable: Pageable): Page<ReportRow>

    fun detail(id: Long): ReportDetailDto?

    /** Manual triage: attach a report (typically from Default) to a project and fire its pipeline. */
    fun assign(reportId: Long, projectId: Long)

    /** Changes the board column; publishes `ReportWorkflowChangedEvent` when the status actually changes. */
    fun moveToWorkflow(reportId: Long, status: WorkflowStatus)

    fun delete(reportId: Long)

    /** Updates the technical pipeline status (used by the pipeline slice while it runs). */
    fun updateStatus(reportId: Long, status: ReportStatus)

    // --- Pipeline execution (ADR-0003) -------------------------------------------------------------------------

    /** Ids of reports in one of [statuses]; used by the pipeline's startup sweep for unfinished work. */
    fun idsWithStatus(statuses: Set<ReportStatus>): List<Long>

    companion object {
        /** Sort properties accepted by [search]. */
        val SORTABLE = setOf("id", "title", "project", "severity", "status", "workflowStatus", "source", "receivedAt")
    }
}
