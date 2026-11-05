package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.service.ConfigCodec
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.action.ActionContext
import com.nominori.helpdesk.pipeline.action.ActionRegistry
import com.nominori.helpdesk.pipeline.model.ExecStatus
import com.nominori.helpdesk.pipeline.model.PipelineStep
import com.nominori.helpdesk.pipeline.model.StepExecution
import com.nominori.helpdesk.pipeline.repository.PipelineStepRepository
import com.nominori.helpdesk.pipeline.repository.StepExecutionRepository
import com.nominori.helpdesk.report.event.ReportAttachedEvent
import com.nominori.helpdesk.report.model.BugReport
import com.nominori.helpdesk.report.model.ReportStatus
import com.nominori.helpdesk.report.repository.BugReportRepository
import com.nominori.helpdesk.summary.service.Anonymizer
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Service
class PipelineRunner(
    private val reports: BugReportRepository,
    private val steps: PipelineStepRepository,
    private val executions: StepExecutionRepository,
    private val actions: ActionRegistry,
    private val codec: ConfigCodec,
    private val connections: ConnectionService,
    private val anonymizer: Anonymizer,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun onAttached(event: ReportAttachedEvent) = execute(event.reportId)

    @Async
    fun runAsync(reportId: Long) = execute(reportId)

    /** Template variables; every piece of free text is anonymised before it can leave the system. */
    fun varsFor(r: BugReport): MutableMap<String, String> = mutableMapOf(
        "report.id" to r.id?.toString().orEmpty(),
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

    /** Runs one action: resolves the step's connection and executes the handler. Never throws. */
    fun runAction(step: PipelineStep, ctx: ActionContext): ActionResult = runCatching {
        val connectionId = step.connectionId ?: error("No connection selected for this step")
        actions.handler(step.type).execute(ctx, connections.resolve(connectionId), codec.decode(step.config))
    }.getOrElse { ActionResult(false, "${it.javaClass.simpleName}: ${it.message}") }

    fun execute(reportId: Long) {
        val report = reports.findWithProject(reportId) ?: return
        reports.updateStatus(reportId, ReportStatus.PROCESSING)
        val ctx = ActionContext(varsFor(report))
        var failed = false
        try {
            for (step in steps.findByProjectIdOrderBySortOrderAsc(report.project.id!!)) {
                if (!step.enabled) continue
                if (step.minSeverity != null && report.severity < step.minSeverity!!) {
                    record(report, step, ExecStatus.SKIPPED, "Below minimum severity ${step.minSeverity}", null)
                    continue
                }
                val result = runAction(step, ctx)
                record(report, step, if (result.success) ExecStatus.SUCCESS else ExecStatus.FAILED, result.message, result.url)
                result.url?.let { ctx.vars["steps.${step.type.name.lowercase()}.url"] = it }
                if (!result.success) {
                    failed = true
                    if (step.stopOnFailure) break
                }
            }
        } catch (e: Exception) {
            log.error("Pipeline for report {} crashed", reportId, e)
            failed = true
        }
        reports.updateStatus(reportId, if (failed) ReportStatus.FAILED else ReportStatus.DONE)
    }

    private fun record(report: BugReport, step: PipelineStep, status: ExecStatus, message: String, url: String?) {
        executions.save(StepExecution(report, step.id, step.type, status, resultUrl = url, message = message.take(2000)))
    }
}
