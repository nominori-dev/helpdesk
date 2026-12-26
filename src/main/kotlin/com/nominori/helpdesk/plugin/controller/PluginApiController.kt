package com.nominori.helpdesk.plugin.controller

import com.nominori.helpdesk.plugin.dto.PluginPrincipal
import com.nominori.helpdesk.plugin.dto.PluginProject
import com.nominori.helpdesk.plugin.dto.PluginReport
import com.nominori.helpdesk.plugin.dto.PluginReportCreated
import com.nominori.helpdesk.plugin.dto.PluginReportDetail
import com.nominori.helpdesk.plugin.dto.PluginSelf
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportDetailDto
import com.nominori.helpdesk.report.dto.ReportFilter
import com.nominori.helpdesk.report.dto.Severity
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.summary.service.Anonymizer
import com.nominori.helpdesk.web.InternalApi
import com.nominori.helpdesk.web.PageDto
import com.nominori.helpdesk.web.toPageDto
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import jakarta.validation.constraints.NotNull
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class PluginStatusRequest(@field:NotNull val status: WorkflowStatus?)

/**
 * Everything a plugin can do in Helpdesk (ADR-0013). Each operation needs a permission of the approved manifest and
 * reaches only the projects an admin allowed; anything else looks as if it did not exist.
 */
@RestController
@RequestMapping("${InternalApi.PLUGIN_PREFIX}/v1")
class PluginApiController(
    private val projects: ProjectService,
    private val reports: ReportService,
    private val anonymizer: Anonymizer,
) {
    @Operation(summary = "The calling plugin with its permissions and projects. `projectIds` is null when it may use all projects.")
    @GetMapping("/me")
    fun me(@AuthenticationPrincipal plugin: PluginPrincipal) = PluginSelf(plugin.key, plugin.displayName, plugin.permissions, plugin.projectIds)

    @Operation(summary = "The projects the plugin may use. Needs `projects:read`.")
    @GetMapping("/projects")
    @PreAuthorize("hasAuthority('projects:read')")
    fun projects(@AuthenticationPrincipal plugin: PluginPrincipal): List<PluginProject> =
        projects.list().filter { plugin.allows(it.id) }.map { PluginProject(it.id, it.name) }

    @Operation(summary = "Reports, newest first; `size` is at most 100. Needs `reports:read`.")
    @GetMapping("/reports")
    @PreAuthorize("hasAuthority('reports:read')")
    fun reports(
        @AuthenticationPrincipal plugin: PluginPrincipal,
        @RequestParam(required = false) projectId: Long?,
        @RequestParam(required = false) workflowStatus: WorkflowStatus?,
        @RequestParam(required = false) severity: Severity?,
        @RequestParam(required = false) q: String?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "50") size: Int,
    ): PageDto<PluginReport> {
        require(page >= 0 && size in 1..100) { "page starts at 0, size is 1 to 100" }
        val filter = ReportFilter(projectId, plugin.projectIds, workflowStatus = workflowStatus, severity = severity, q = q)
        return reports.search(filter, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "receivedAt"))).toPageDto {
            PluginReport(it.id, it.projectId, it.project, anonymizer.apply(it.title), it.severity, it.status, it.workflowStatus, it.source, it.receivedAt)
        }
    }

    @Operation(summary = "One report with its texts and summary. Needs `reports:read`.")
    @GetMapping("/reports/{id}")
    @PreAuthorize("hasAuthority('reports:read')")
    fun report(@AuthenticationPrincipal plugin: PluginPrincipal, @PathVariable id: Long): PluginReportDetail = find(plugin, id).let {
        PluginReportDetail(
            it.id, it.project.id, it.project.name, anonymizer.apply(it.title), it.severity, it.status, it.workflowStatus, it.source, it.receivedAt,
            description = anonymizer.apply(it.description), appVersion = it.appVersion, os = anonymizer.apply(it.os),
            stackTrace = anonymizer.apply(it.stackTrace), reproSteps = anonymizer.apply(it.reproSteps), summary = it.summaryMarkdown.orEmpty(),
        )
    }

    @Operation(summary = "Creates a report that is marked as made by the plugin. Needs `reports:write`.")
    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('reports:write')")
    fun createReport(@AuthenticationPrincipal plugin: PluginPrincipal, @Valid @RequestBody req: CreateIssueRequest): PluginReportCreated {
        if (!plugin.allows(req.projectId) || projects.get(req.projectId) == null) throw NoSuchElementException("Project not found")
        return PluginReportCreated(reports.createManual(req, plugin = plugin.displayName).id)
    }

    @Operation(summary = "Moves a report to another column of the board. Needs `reports:write`.")
    @PatchMapping("/reports/{id}/workflow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('reports:write')")
    fun changeStatus(@AuthenticationPrincipal plugin: PluginPrincipal, @PathVariable id: Long, @Valid @RequestBody req: PluginStatusRequest) =
        reports.moveToWorkflow(find(plugin, id).id, req.status!!)

    private fun find(plugin: PluginPrincipal, id: Long): ReportDetailDto =
        reports.detail(id)?.takeIf { plugin.allows(it.project.id) } ?: throw NoSuchElementException("Report not found")
}
