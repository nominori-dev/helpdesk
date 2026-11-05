package com.nominori.helpdesk.pipeline.action

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.pipeline.model.StepType
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper

/**
 * Template variables (all report text is anonymised) plus outputs of earlier steps
 * (e.g. `steps.github.url`).
 */
class ActionContext(val vars: MutableMap<String, String>) {
    val title: String get() = vars["report.title"].orEmpty()
    val summary: String get() = vars["summary"].orEmpty()
}

/**
 * Implement + register as a Spring bean to add a new pipeline action type.
 * [fields] describe the per-step options; credentials come from the selected connection.
 */
interface ActionHandler {
    val type: StepType
    val fields: List<FieldSpec>
    fun execute(ctx: ActionContext, connection: Map<String, String>, config: Map<String, String>): ActionResult
}

@Component
class ActionRegistry(handlers: List<ActionHandler>) {
    private val byType = handlers.associateBy { it.type }
    fun handler(type: StepType): ActionHandler = byType.getValue(type)
}

object Templates {
    private val placeholder = Regex("\\{\\{\\s*([\\w.]+)\\s*}}")

    fun render(template: String, vars: Map<String, String>, jsonEscape: Boolean, json: JsonMapper): String =
        placeholder.replace(template) { m ->
            val value = vars[m.groupValues[1]].orEmpty()
            if (jsonEscape) json.writeValueAsString(value).let { it.substring(1, it.length - 1) } else value
        }
}
