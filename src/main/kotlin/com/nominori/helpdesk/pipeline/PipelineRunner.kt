package com.nominori.helpdesk.pipeline

import com.nominori.helpdesk.report.BugReport
import com.nominori.helpdesk.report.BugReportRepository
import com.nominori.helpdesk.report.ReportAttachedEvent
import com.nominori.helpdesk.report.ReportStatus
import com.nominori.helpdesk.summary.Anonymizer
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.Async
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue

@Configuration
@EnableAsync
class AsyncConfig

/** Reads/writes step config JSON, encrypting the fields the handler marks as secret. */
@Component
class StepConfigCodec(
    private val json: JsonMapper,
    private val cipher: SecretCipher,
    handlers: List<ActionHandler>,
) {
    private val handlerByType = handlers.associateBy { it.type }

    fun handler(type: StepType): ActionHandler = handlerByType.getValue(type)

    /** Decrypted values, for execution only. */
    fun decode(stored: String): Map<String, String> =
        json.readValue<Map<String, String>>(stored).mapValues { cipher.decrypt(it.value) }

    /** Values safe to show in the UI: secrets are blanked. */
    fun masked(type: StepType, stored: String): Map<String, String> {
        val secrets = handler(type).fields.filter { it.secret }.map { it.name }.toSet()
        return json.readValue<Map<String, String>>(stored).mapValues { if (it.key in secrets) "" else it.value }
    }

    /** A blank secret keeps the previously stored value (secrets are write-only in the UI). */
    fun encode(type: StepType, input: Map<String, String>, existingStored: String?): String {
        val existing = existingStored?.let { json.readValue<Map<String, String>>(it) }.orEmpty()
        val out = LinkedHashMap<String, String>()
        for (f in handler(type).fields) {
            val v = input[f.name].orEmpty().let { if (f.multiline) it.trim() else it.trim() }
            out[f.name] = when {
                f.secret && v.isEmpty() -> existing[f.name].orEmpty()
                f.secret -> cipher.encrypt(v)
                else -> v
            }
            require(!f.required || out[f.name]!!.isNotEmpty()) { "${f.label} is required" }
        }
        return json.writeValueAsString(out)
    }
}

@Service
class PipelineRunner(
    private val reports: BugReportRepository,
    private val steps: PipelineStepRepository,
    private val executions: StepExecutionRepository,
    private val codec: StepConfigCodec,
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
                val result = runCatching { codec.handler(step.type).execute(ctx, codec.decode(step.config)) }
                    .getOrElse { ActionResult(false, "${it.javaClass.simpleName}: ${it.message}") }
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
