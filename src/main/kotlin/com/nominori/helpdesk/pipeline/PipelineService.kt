package com.nominori.helpdesk.pipeline

import com.nominori.helpdesk.project.ProjectRepository
import com.nominori.helpdesk.report.BugReport
import com.nominori.helpdesk.report.Severity
import com.nominori.helpdesk.summary.MarkdownSummaryGenerator
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** UI-facing operations on a project's pipeline. */
@Service
class PipelineService(
    private val steps: PipelineStepRepository,
    private val projects: ProjectRepository,
    private val codec: StepConfigCodec,
    private val runner: PipelineRunner,
    private val summaries: MarkdownSummaryGenerator,
) {
    fun fields(type: StepType): List<FieldSpec> = codec.handler(type).fields

    fun list(projectId: Long): List<PipelineStep> = steps.findByProjectIdOrderBySortOrderAsc(projectId)

    fun maskedValues(step: PipelineStep): Map<String, String> = codec.masked(step.type, step.config)

    /** One-line description of a step for list views (never includes secrets). */
    fun describe(step: PipelineStep): String {
        val v = codec.masked(step.type, step.config)
        return when (step.type) {
            StepType.GITHUB -> v["repo"].orEmpty()
            StepType.GITLAB -> "${v["baseUrl"]} · ${v["projectId"]}"
            StepType.CUSTOM_HTTP -> "${v["method"]} ${v["url"]}"
        }
    }

    @Transactional
    fun save(
        projectId: Long, stepId: Long?, type: StepType, values: Map<String, String>,
        minSeverity: Severity?, stopOnFailure: Boolean, enabled: Boolean,
    ): PipelineStep {
        val existing = stepId?.let { steps.findById(it).orElseThrow() }
        val config = codec.encode(type, values, existing?.takeIf { it.type == type }?.config)
        if (existing != null) {
            existing.type = type
            existing.config = config
            existing.minSeverity = minSeverity
            existing.stopOnFailure = stopOnFailure
            existing.enabled = enabled
            return existing
        }
        val project = projects.findById(projectId).orElseThrow()
        val next = (steps.findByProjectIdOrderBySortOrderAsc(projectId).maxOfOrNull { it.sortOrder } ?: 0) + 1
        return steps.save(PipelineStep(project, next, type, config, enabled, minSeverity, stopOnFailure))
    }

    @Transactional
    fun delete(stepId: Long) {
        val step = steps.findById(stepId).orElseThrow()
        val projectId = step.project.id!!
        steps.delete(step)
        steps.flush()
        steps.findByProjectIdOrderBySortOrderAsc(projectId).forEachIndexed { i, s -> s.sortOrder = i + 1 }
    }

    @Transactional
    fun move(stepId: Long, delta: Int) {
        val step = steps.findById(stepId).orElseThrow()
        val all = steps.findByProjectIdOrderBySortOrderAsc(step.project.id!!).toMutableList()
        val from = all.indexOfFirst { it.id == stepId }
        val to = from + delta
        if (to !in all.indices) return
        all.add(to, all.removeAt(from))
        all.forEachIndexed { i, s -> s.sortOrder = i + 1 }
    }

    @Transactional
    fun setEnabled(stepId: Long, enabled: Boolean) {
        steps.findById(stepId).orElseThrow().enabled = enabled
    }

    /** Runs a single step against a sample report (real external call!). Blank secrets reuse the stored ones. */
    fun test(projectId: Long, stepId: Long?, type: StepType, values: Map<String, String>): ActionResult {
        val existing = stepId?.let { steps.findById(it).orElse(null) }
        val config = runCatching { codec.encode(type, values, existing?.takeIf { it.type == type }?.config) }
            .getOrElse { return ActionResult(false, it.message ?: "Invalid configuration") }
        val project = projects.findById(projectId).orElseThrow()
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
        val ctx = ActionContext(runner.varsFor(sample))
        return runCatching { codec.handler(type).execute(ctx, codec.decode(config)) }
            .getOrElse { ActionResult(false, "${it.javaClass.simpleName}: ${it.message}") }
    }

    fun rerun(reportId: Long) = runner.runAsync(reportId)
}
