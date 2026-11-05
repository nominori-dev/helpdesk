package com.nominori.helpdesk.pipeline

import tools.jackson.databind.json.JsonMapper

/** Describes one configuration field; the UI builds step forms from these. */
data class FieldSpec(
    val name: String,
    val label: String,
    val secret: Boolean = false,
    val required: Boolean = true,
    val multiline: Boolean = false,
    val placeholder: String = "",
    val default: String = "",
)

data class ActionResult(val success: Boolean, val message: String, val url: String? = null)

/**
 * Template variables (all report text is anonymised) plus outputs of earlier steps
 * (e.g. `steps.github.url`).
 */
class ActionContext(val vars: MutableMap<String, String>) {
    val title: String get() = vars["report.title"].orEmpty()
    val summary: String get() = vars["summary"].orEmpty()
}

/** Implement + register as a Spring bean to add a new pipeline action type. */
interface ActionHandler {
    val type: StepType
    val fields: List<FieldSpec>
    fun execute(ctx: ActionContext, config: Map<String, String>): ActionResult
}

object Templates {
    private val placeholder = Regex("\\{\\{\\s*([\\w.]+)\\s*}}")

    fun render(template: String, vars: Map<String, String>, jsonEscape: Boolean, json: JsonMapper): String =
        placeholder.replace(template) { m ->
            val value = vars[m.groupValues[1]].orEmpty()
            if (jsonEscape) json.writeValueAsString(value).let { it.substring(1, it.length - 1) } else value
        }
}
