package com.nominori.helpdesk.pipeline.dto

import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.report.dto.Severity
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

/**
 * An action type a step can use, with the connection type it needs and its per-step option fields. Plugin actions
 * have [pluginType], may need a connection of [connectionPluginType], or no connection at all ([connectionType] null).
 */
data class StepTypeDto(
    val type: StepType,
    val label: String,
    val connectionType: ConnectionType?,
    val fields: List<FieldSpec>,
    val pluginType: String? = null,
    val connectionPluginType: String? = null,
)

/** Body of create (`POST /projects/{projectId}/steps`) and update (`PUT /steps/{id}`). */
data class StepWriteRequest(
    @field:NotNull val type: StepType?,
    /** Required unless the action is a plugin action that needs no connection. */
    val connectionId: Long?,
    @field:Size(max = 50) val values: Map<String, String> = emptyMap(),
    val minSeverity: Severity? = null,
    val stopOnFailure: Boolean = false,
    val enabled: Boolean = true,
    @field:Size(max = 100) val pluginType: String? = null,
)

/** Body of `POST /steps/test`: runs one (unsaved) step against a sample report of [projectId]. */
data class StepTestRequest(
    @field:NotNull val projectId: Long?,
    @field:NotNull val type: StepType?,
    val connectionId: Long?,
    @field:Size(max = 50) val values: Map<String, String> = emptyMap(),
    @field:Size(max = 100) val pluginType: String? = null,
)

data class StepMoveRequest(@field:NotNull val delta: Int?)

data class StepEnabledRequest(@field:NotNull val enabled: Boolean?)
