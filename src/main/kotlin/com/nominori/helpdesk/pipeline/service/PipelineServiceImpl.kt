package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.service.ConfigCodec
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.action.ActionContext
import com.nominori.helpdesk.pipeline.action.ActionRegistry
import com.nominori.helpdesk.pipeline.dto.StepDto
import com.nominori.helpdesk.pipeline.dto.StepExecutionDto
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.dto.toDto
import com.nominori.helpdesk.pipeline.model.PipelineStep
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.repository.PipelineStepRepository
import com.nominori.helpdesk.pipeline.repository.StepExecutionRepository
import com.nominori.helpdesk.project.repository.ProjectRepository
import com.nominori.helpdesk.report.model.BugReport
import com.nominori.helpdesk.report.model.Severity
import com.nominori.helpdesk.summary.service.SummaryGenerator
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PipelineServiceImpl(
    private val steps: PipelineStepRepository,
    private val executions: StepExecutionRepository,
    private val projects: ProjectRepository,
    private val actions: ActionRegistry,
    private val codec: ConfigCodec,
    private val connections: ConnectionService,
    private val runner: PipelineRunner,
    private val summaries: SummaryGenerator,
) : PipelineService {

    override fun fields(type: StepType): List<FieldSpec> = actions.handler(type).fields

    @Transactional(readOnly = true)
    override fun list(projectId: Long): List<StepDto> {
        val names = connections.list().associate { it.id to it.name }
        return steps.findByProjectIdOrderBySortOrderAsc(projectId).map { toDto(it, names) }
    }

    @Transactional
    override fun save(req: StepSaveRequest): StepDto {
        val connectionId = req.connectionId
        requireNotNull(connectionId) { "Choose a connection" }
        val connection = requireNotNull(connections.get(connectionId)) { "Connection not found" }
        require(connection.type == req.type.connectionType) {
            "Step type ${req.type.label} needs a ${req.type.connectionType.label} connection"
        }
        val existing = req.stepId?.let { steps.findById(it).orElseThrow() }
        val config = codec.encode(fields(req.type), req.values, null)
        val saved = if (existing != null) {
            existing.type = req.type
            existing.config = config
            existing.connectionId = connectionId
            existing.minSeverity = req.minSeverity
            existing.stopOnFailure = req.stopOnFailure
            existing.enabled = req.enabled
            existing
        } else {
            val project = projects.findById(req.projectId).orElseThrow()
            val next = (steps.findByProjectIdOrderBySortOrderAsc(req.projectId).maxOfOrNull { it.sortOrder } ?: 0) + 1
            steps.save(
                PipelineStep(
                    project, next, req.type, config, req.enabled, req.minSeverity, req.stopOnFailure, connectionId,
                )
            )
        }
        return toDto(saved, mapOf(connection.id to connection.name))
    }

    @Transactional
    override fun delete(stepId: Long) {
        val step = steps.findById(stepId).orElseThrow()
        val projectId = step.project.id!!
        steps.delete(step)
        steps.flush()
        steps.findByProjectIdOrderBySortOrderAsc(projectId).forEachIndexed { i, s -> s.sortOrder = i + 1 }
    }

    @Transactional
    override fun move(stepId: Long, delta: Int) {
        val step = steps.findById(stepId).orElseThrow()
        val all = steps.findByProjectIdOrderBySortOrderAsc(step.project.id!!).toMutableList()
        val from = all.indexOfFirst { it.id == stepId }
        val to = from + delta
        if (to !in all.indices) return
        all.add(to, all.removeAt(from))
        all.forEachIndexed { i, s -> s.sortOrder = i + 1 }
    }

    @Transactional
    override fun setEnabled(stepId: Long, enabled: Boolean) {
        steps.findById(stepId).orElseThrow().enabled = enabled
    }

    override fun test(req: StepSaveRequest): ActionResult {
        val config = runCatching { codec.encode(fields(req.type), req.values, null) }
            .getOrElse { return ActionResult(false, it.message ?: "Invalid configuration") }
        val project = projects.findById(req.projectId).orElseThrow()
        val sample = BugReport(
            project = project,
            title = "[TEST] Sample report from Helpdesk",
            description = "This is a test request triggered from the pipeline editor.",
            severity = Severity.LOW,
            appVersion = "0.0.0-test",
            os = "TestOS 1.0",
            reproSteps = "1. Open the pipeline editor\n2. Press Test",
        )
        sample.summaryMarkdown = summaries.generate(sample)
        val step = PipelineStep(project, 0, req.type, config, connectionId = req.connectionId)
        return runner.runAction(step, ActionContext(runner.varsFor(sample)))
    }

    override fun rerun(reportId: Long) = runner.runAsync(reportId)

    @Transactional(readOnly = true)
    override fun executions(reportId: Long): List<StepExecutionDto> =
        executions.findByReportIdOrderByStartedAtAsc(reportId).map { it.toDto() }

    private fun toDto(step: PipelineStep, connectionNames: Map<Long, String>): StepDto {
        val values = codec.decode(step.config)
        val connectionName = step.connectionId?.let { connectionNames[it] }
        val target = when (step.type) {
            StepType.GITHUB -> values["repo"].orEmpty()
            StepType.GITLAB -> values["projectId"].orEmpty()
            StepType.CUSTOM_HTTP -> values["method"].orEmpty()
        }
        return StepDto(
            step.id!!, step.project.id!!, step.sortOrder, step.type, step.connectionId, connectionName, values,
            description = listOfNotNull(connectionName ?: "no connection", target.ifBlank { null }).joinToString(" · "),
            minSeverity = step.minSeverity, stopOnFailure = step.stopOnFailure, enabled = step.enabled,
        )
    }
}
