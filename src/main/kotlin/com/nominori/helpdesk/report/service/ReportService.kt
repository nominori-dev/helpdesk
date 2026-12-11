package com.nominori.helpdesk.report.service

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportAccepted
import com.nominori.helpdesk.report.dto.ReportDetailDto
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.dto.ReportRow
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.WorkflowStatus

interface ReportService {
    /**
     * Routing rules:
     *  - a project key delivers to its own project when the payload name matches it, otherwise to Default;
     *  - the Default project's key may deliver to any existing project by name, otherwise to Default.
     */
    fun resolveTarget(keyOwner: ProjectDto, requestedName: String?): ProjectDto

    /** Ingest from the public API. */
    fun accept(keyOwner: ProjectDto, req: ReportRequest): ReportAccepted

    /** Manually entered issue. */
    fun createManual(req: CreateIssueRequest): ReportAccepted

    fun recent(limit: Int = 500): List<ReportRow>

    /** Reports of one project, or of all projects when [projectId] is null (used by the kanban board). */
    fun board(projectId: Long?, limit: Int = 500): List<ReportRow>

    fun detail(id: Long): ReportDetailDto?

    /** Manual triage: attach a report (typically from Default) to a project and fire its pipeline. */
    fun assign(reportId: Long, projectId: Long)

    fun moveToWorkflow(reportId: Long, status: WorkflowStatus)

    fun delete(reportId: Long)

    /** Updates the technical pipeline status (used by the pipeline slice while it runs). */
    fun updateStatus(reportId: Long, status: ReportStatus)
}
