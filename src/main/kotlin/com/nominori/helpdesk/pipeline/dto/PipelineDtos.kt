package com.nominori.helpdesk.pipeline.dto

import com.nominori.helpdesk.pipeline.model.ExecStatus
import com.nominori.helpdesk.pipeline.model.StepExecution
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.Severity
import java.time.Instant

/** Secret-free view of a step. [values] are the per-step options (no credentials live here). */
data class StepDto(
    val id: Long,
    val projectId: Long,
    val sortOrder: Int,
    val type: StepType,
    val connectionId: Long?,
    val connectionName: String?,
    val values: Map<String, String>,
    val description: String,
    val minSeverity: Severity?,
    val stopOnFailure: Boolean,
    val enabled: Boolean,
    /** Name of the action, e.g. "GitHub issue" or the name a plugin gives it. */
    val typeLabel: String = type.label,
    /** Which plugin action this is, when [type] is PLUGIN. */
    val pluginType: String? = null,
)

data class StepSaveRequest(
    val projectId: Long,
    val stepId: Long? = null,
    val type: StepType,
    val connectionId: Long?,
    val values: Map<String, String> = emptyMap(),
    val minSeverity: Severity? = null,
    val stopOnFailure: Boolean = false,
    val enabled: Boolean = true,
    val pluginType: String? = null,
)

data class StepExecutionDto(
    val startedAt: Instant,
    val stepType: StepType,
    val status: ExecStatus,
    val resultUrl: String?,
    val message: String?,
    val stepLabel: String = stepType.label,
)

fun StepExecution.toDto() = StepExecutionDto(startedAt, stepType, status, resultUrl, message, stepLabel ?: stepType.label)

/** What a [PipelineProgressDto] reports: a run started, one step finished, or the run ended. */
enum class ProgressKind { RUN_STARTED, STEP, RUN_FINISHED }

/**
 * Live pipeline progress, pushed to the admin frontend over SSE. Deliberately small: ids, statuses and the
 * step's result URL only, never report text, step messages, secrets or tokens.
 */
data class PipelineProgressDto(
    val kind: ProgressKind,
    val reportId: Long,
    val reportStatus: ReportStatus,
    val stepId: Long? = null,
    val stepType: StepType? = null,
    val step: String? = null,
    val stepStatus: ExecStatus? = null,
    val url: String? = null,
)
