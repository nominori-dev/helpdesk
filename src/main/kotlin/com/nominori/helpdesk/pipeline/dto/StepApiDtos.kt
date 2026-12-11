package com.nominori.helpdesk.pipeline.dto

import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.report.dto.Severity
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

/** An action type a step can use, with the connection type it needs and its per-step option fields. */
data class StepTypeDto(
    val type: StepType,
    val label: String,
    val connectionType: ConnectionType,
    val fields: List<FieldSpec>,
)

/** Body of create (`POST /projects/{projectId}/steps`) and update (`PUT /steps/{id}`). */
data class StepWriteRequest(
    @field:NotNull val type: StepType?,
    @field:NotNull val connectionId: Long?,
    @field:Size(max = 50) val values: Map<String, String> = emptyMap(),
    val minSeverity: Severity? = null,
    val stopOnFailure: Boolean = false,
    val enabled: Boolean = true,
)

/** Body of `POST /steps/test`: runs one (unsaved) step against a sample report of [projectId]. */
data class StepTestRequest(
    @field:NotNull val projectId: Long?,
    @field:NotNull val type: StepType?,
    @field:NotNull val connectionId: Long?,
    @field:Size(max = 50) val values: Map<String, String> = emptyMap(),
)

data class StepMoveRequest(@field:NotNull val delta: Int?)

data class StepEnabledRequest(@field:NotNull val enabled: Boolean?)
