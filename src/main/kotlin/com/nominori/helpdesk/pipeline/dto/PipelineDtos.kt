package com.nominori.helpdesk.pipeline.dto

import com.nominori.helpdesk.pipeline.model.ExecStatus
import com.nominori.helpdesk.pipeline.model.StepExecution
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.report.model.Severity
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
)

data class StepExecutionDto(
    val startedAt: Instant,
    val stepType: StepType,
    val status: ExecStatus,
    val resultUrl: String?,
    val message: String?,
)

fun StepExecution.toDto() = StepExecutionDto(startedAt, stepType, status, resultUrl, message)
