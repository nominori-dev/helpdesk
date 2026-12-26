package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.service.ConfigCodec
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.action.ActionContext
import com.nominori.helpdesk.pipeline.action.ActionRegistry
import com.nominori.helpdesk.pipeline.action.Templates
import com.nominori.helpdesk.pipeline.dto.PipelineProgressDto
import com.nominori.helpdesk.pipeline.event.IssueLinkedEvent
import com.nominori.helpdesk.pipeline.dto.ProgressKind
import com.nominori.helpdesk.pipeline.model.ExecStatus
import com.nominori.helpdesk.pipeline.model.PipelineStep
import com.nominori.helpdesk.pipeline.extension.PluginStepGateway
import com.nominori.helpdesk.pipeline.extension.PluginStepRun
import com.nominori.helpdesk.pipeline.model.StepExecution
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.repository.PipelineStepRepository
import com.nominori.helpdesk.pipeline.repository.StepExecutionRepository
import com.nominori.helpdesk.report.dto.ReportDetailDto
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.event.ReportAttachedEvent
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.summary.service.Anonymizer
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.modulith.events.ApplicationModuleListener
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Runs a project's pipeline for a report (ADR-0003).
 *
 * Triggered by durable events (stored in the event publication registry by the publishing transaction and
 * re-submitted after a restart). Runs are idempotent: a step that already has a SUCCESS execution for the report
 * is skipped and its result URL is restored, so a re-run only executes failed and not-yet-run steps and never
 * creates duplicate external issues. Transient step failures are retried with exponential backoff.
 *
 * Listeners run without a surrounding transaction (each step execution is committed on its own), so progress is
 * visible while the run is going and a crash mid-run keeps the record of the steps that already succeeded.
 */
@Service
class PipelineRunner(
    private val reports: ReportService,
    private val steps: PipelineStepRepository,
    private val executions: StepExecutionRepository,
    private val actions: ActionRegistry,
    private val codec: ConfigCodec,
    private val connections: ConnectionService,
    private val anonymizer: Anonymizer,
    private val props: PipelineProperties,
    private val progress: PipelineProgressBroadcaster,
    private val publisher: ApplicationEventPublisher,
    private val plugins: PluginStepGateway,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    fun onAttached(event: ReportAttachedEvent) = execute(event.reportId)

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    fun onRunRequested(event: PipelineRunRequestedEvent) = execute(event.reportId)

    /** Template variables; every piece of free text is anonymised before it can leave the system. */
    fun varsFor(r: ReportDetailDto): MutableMap<String, String> = mutableMapOf(
        "report.id" to r.id.toString(),
        "report.title" to anonymizer.apply(r.title),
        "report.description" to anonymizer.apply(r.description),
        "report.severity" to r.severity.name,
        "report.app_version" to r.appVersion.orEmpty(),
        "report.os" to anonymizer.apply(r.os),
        "report.stack_trace" to anonymizer.apply(r.stackTrace),
        "report.repro_steps" to anonymizer.apply(r.reproSteps),
        "report.received_at" to r.receivedAt.toString(),
        "report.project" to r.project.name,
        "summary" to r.summaryMarkdown.orEmpty(),
    )

    /** Runs one action attempt: resolves the step's connection and executes the handler. Never throws. */
    fun runAction(step: PipelineStep, ctx: ActionContext): ActionResult = runCatching {
        if (step.type == StepType.PLUGIN) {
            runPluginAction(step, ctx)
        } else {
            val connectionId = step.connectionId ?: error("No connection selected for this step")
            actions.handler(step.type).execute(ctx, connections.resolve(connectionId), codec.decode(step.config))
        }
    }.getOrElse { ActionResult(false, "${it.javaClass.simpleName}: ${it.message}") }

    private fun runPluginAction(step: PipelineStep, ctx: ActionContext): ActionResult {
        val test = step.id == null
        return plugins.execute(
            step.pluginType ?: error("Unknown plugin action"),
            PluginStepRun(
                projectId = ctx.projectId ?: error("No project"),
                idempotencyKey = if (test) "test-${UUID.randomUUID()}" else "report-${ctx.vars["report.id"]}-step-${step.id}",
                test = test,
                vars = ctx.vars.toMap(),
                connection = step.connectionId?.let(connections::resolve),
                config = codec.decode(step.config).mapValues { Templates.render(it.value, ctx.vars) },
            ),
        )
    }

    /** Name of the step's action; for plugin actions the name the plugin gives it. */
    fun label(step: PipelineStep): String = step.pluginType?.let { plugins.stepType(it)?.label ?: it } ?: step.type.label

    /** Runs the pipeline; runs of the same report are serialised so the idempotency check cannot race. */
    fun execute(reportId: Long) = withReportLock(reportId) { run(reportId) }

    private fun run(reportId: Long) {
        val report = reports.detail(reportId) ?: return
        reports.updateStatus(reportId, ReportStatus.PROCESSING)
        progress.publish(PipelineProgressDto(ProgressKind.RUN_STARTED, reportId, ReportStatus.PROCESSING))
        val ctx = ActionContext(varsFor(report), report.project.id)
        // Latest SUCCESS per step: those steps are done for this report and must not run again.
        val succeeded = executions.findByReportIdOrderByStartedAtAsc(reportId)
            .filter { it.status == ExecStatus.SUCCESS && it.stepId != null }
            .associateBy { it.stepId!! }
        var failed = false
        try {
            for (step in steps.findByProjectIdOrderBySortOrderAsc(report.project.id)) {
                if (!step.enabled) continue
                val done = succeeded[step.id]
                if (done != null) {
                    done.resultUrl?.let { ctx.vars[urlVar(step)] = it }
                    stepProgress(reportId, step, ExecStatus.SKIPPED, done.resultUrl)
                    continue
                }
                if (step.minSeverity != null && report.severity < step.minSeverity!!) {
                    record(report, step, ExecStatus.SKIPPED, "Below minimum severity ${step.minSeverity}", null)
                    continue
                }
                val result = runWithRetry(reportId, step, ctx)
                val status = if (result.success) ExecStatus.SUCCESS else ExecStatus.FAILED
                record(report, step, status, result.message, result.url)
                result.url?.let { ctx.vars[urlVar(step)] = it }
                if (result.success) linkIssue(reportId, step, result)
                if (!result.success) {
                    failed = true
                    if (step.stopOnFailure) break
                }
            }
        } catch (e: InterruptedException) {
            // Shutting down: leave the report PROCESSING and the event publication incomplete; it is re-run on start.
            Thread.currentThread().interrupt()
            throw e
        } catch (e: Exception) {
            log.error("Pipeline for report {} crashed", reportId, e)
            failed = true
        }
        val final = if (failed) ReportStatus.FAILED else ReportStatus.DONE
        reports.updateStatus(reportId, final)
        progress.publish(PipelineProgressDto(ProgressKind.RUN_FINISHED, reportId, final))
    }

    /** Retries transient failures ([ActionResult.retryable]) with exponential backoff; others fail immediately. */
    private fun runWithRetry(reportId: Long, step: PipelineStep, ctx: ActionContext): ActionResult {
        val retry = props.retry
        var attempt = 1
        while (true) {
            val result = runAction(step, ctx)
            if (result.success || !result.retryable || attempt >= retry.maxAttempts) {
                return if (!result.success && attempt > 1) result.copy(message = "${result.message} (after $attempt attempts)")
                else result
            }
            val delay = retry.backoff(attempt)
            // the result message may echo remote response bodies; keep it out of the log
            log.info(
                "Step {} ({}) of report {} failed transiently, attempt {}/{}; retrying in {} ms",
                step.id, step.type, reportId, attempt, retry.maxAttempts, delay.toMillis(),
            )
            Thread.sleep(delay.toMillis())
            attempt++
        }
    }

    /** Hands a created external issue to the issue sync slice; a failure there never fails the pipeline. */
    private fun linkIssue(reportId: Long, step: PipelineStep, result: ActionResult) {
        val ref = result.externalRef ?: return
        val connectionId = step.connectionId ?: return
        runCatching {
            publisher.publishEvent(
                IssueLinkedEvent(reportId, connectionId, step.type.connectionType, ref.project, ref.number, result.url)
            )
        }.onFailure { log.warn("Could not record the issue link of report {} (step {})", reportId, step.id, it) }
    }

    /** `steps.github.url`; for a plugin action `steps.<plugin>.<step>.url`. */
    private fun urlVar(step: PipelineStep) = "steps.${step.pluginType?.replace('/', '.') ?: step.type.name.lowercase()}.url"

    private fun record(report: ReportDetailDto, step: PipelineStep, status: ExecStatus, message: String, url: String?) {
        val label = step.pluginType?.let { label(step) }
        executions.save(StepExecution(report.id, step.id, step.type, status, resultUrl = url, message = message.take(2000), stepLabel = label))
        stepProgress(report.id, step, status, url)
    }

    private fun stepProgress(reportId: Long, step: PipelineStep, status: ExecStatus, url: String?) =
        progress.publish(
            PipelineProgressDto(
                ProgressKind.STEP, reportId, ReportStatus.PROCESSING, step.id, step.type, label(step), status, url,
            )
        )

    private class ReportLock {
        val lock = ReentrantLock()
        var holders = 0
    }

    private val locks = ConcurrentHashMap<Long, ReportLock>()

    private fun <T> withReportLock(reportId: Long, block: () -> T): T {
        val entry = locks.compute(reportId) { _, l -> (l ?: ReportLock()).also { it.holders++ } }!!
        try {
            return entry.lock.withLock(block)
        } finally {
            locks.compute(reportId) { _, l -> if (l == null || --l.holders == 0) null else l }
        }
    }
}
