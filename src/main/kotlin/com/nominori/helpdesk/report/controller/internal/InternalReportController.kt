package com.nominori.helpdesk.report.controller.internal

import org.springdoc.core.annotations.ParameterObject
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportAccepted
import com.nominori.helpdesk.report.dto.ReportDetailDto
import com.nominori.helpdesk.report.dto.ReportFilter
import com.nominori.helpdesk.report.dto.ReportRow
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.Severity
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.service.ReportExecutionDto
import com.nominori.helpdesk.report.service.ReportPipelineGateway
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.web.InternalApi
import com.nominori.helpdesk.web.PageDto
import com.nominori.helpdesk.web.toPageDto
import jakarta.validation.Valid
import jakarta.validation.constraints.NotNull
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.web.PageableDefault
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class WorkflowChangeRequest(@field:NotNull val status: WorkflowStatus?)

data class AssignRequest(@field:NotNull val projectId: Long?)

/** Report detail screen: the report plus its pipeline step executions (oldest first). */
data class ReportDetailResponse(val report: ReportDetailDto, val executions: List<ReportExecutionDto>)

/** One kanban column; every [WorkflowStatus] is present, in workflow order, even when empty. */
data class BoardColumnDto(val status: WorkflowStatus, val label: String, val items: List<ReportRow>)

/** Reports for the admin frontend (list, kanban board, detail, triage). */
@RestController
@RequestMapping("${InternalApi.PREFIX}/reports")
class InternalReportController(
    private val reports: ReportService,
    private val pipeline: ReportPipelineGateway,
) {

    /** Sortable by `id, title, project, severity, status, workflowStatus, source, receivedAt`; default newest first. */
    @GetMapping
    fun list(
        @RequestParam(required = false) projectId: Long?,
        @RequestParam(required = false) status: ReportStatus?,
        @RequestParam(required = false) workflowStatus: WorkflowStatus?,
        @RequestParam(required = false) severity: Severity?,
        @RequestParam(required = false) q: String?,
        @ParameterObject @PageableDefault(size = 50, sort = ["receivedAt"], direction = Sort.Direction.DESC) pageable: Pageable,
    ): PageDto<ReportRow> =
        reports.search(ReportFilter(projectId, status = status, workflowStatus = workflowStatus, severity = severity, q = q), pageable).toPageDto { it }

    @GetMapping("/board")
    fun board(@RequestParam(required = false) projectId: Long?): List<BoardColumnDto> {
        val rows = reports.board(projectId).groupBy { it.workflowStatus }
        return WorkflowStatus.entries.map { BoardColumnDto(it, it.label, rows[it].orEmpty()) }
    }

    @GetMapping("/{id}")
    fun detail(@PathVariable id: Long): ReportDetailResponse {
        val report = reports.detail(id) ?: throw NoSuchElementException("Report not found")
        return ReportDetailResponse(report, pipeline.executions(id))
    }

    /** Manually entered issue. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody req: CreateIssueRequest): ReportAccepted = reports.createManual(req)

    @PatchMapping("/{id}/workflow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun moveToWorkflow(@PathVariable id: Long, @Valid @RequestBody req: WorkflowChangeRequest) =
        reports.moveToWorkflow(id, req.status!!)

    /** Attaches the report to a project and runs that project's pipeline (not for the Default project). */
    @PostMapping("/{id}/assign")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun assign(@PathVariable id: Long, @Valid @RequestBody req: AssignRequest) = reports.assign(id, req.projectId!!)

    /** Starts the project's pipeline again; progress shows up in the report's status and executions. */
    @PostMapping("/{id}/rerun")
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun rerun(@PathVariable id: Long) {
        reports.detail(id) ?: throw NoSuchElementException("Report not found")
        pipeline.rerun(id)
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: Long) = reports.delete(id)
}
