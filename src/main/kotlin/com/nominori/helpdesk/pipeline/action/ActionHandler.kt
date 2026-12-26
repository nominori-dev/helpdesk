package com.nominori.helpdesk.pipeline.action

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.pipeline.model.StepType
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClientResponseException
import tools.jackson.databind.json.JsonMapper

/**
 * Template variables (all report text is anonymised) plus outputs of earlier steps
 * (e.g. `steps.github.url`).
 */
class ActionContext(val vars: MutableMap<String, String>, val projectId: Long? = null) {
    val title: String get() = vars["report.title"].orEmpty()
    val summary: String get() = vars["summary"].orEmpty()
}

/**
 * Runs one HTTP-based action attempt and turns exceptions into a classified failure: network errors, timeouts,
 * HTTP 5xx and 429 are retryable; other 4xx and configuration errors are permanent. Retrying is left to the
 * pipeline runner (with backoff), so this never retries itself.
 */
fun classifiedHttpCall(block: () -> ActionResult): ActionResult =
    try {
        block()
    } catch (e: RestClientResponseException) {
        val status = e.statusCode
        ActionResult(
            false, "HTTP ${status.value()}: ${e.responseBodyAsString.take(300)}",
            retryable = status.is5xxServerError || status.value() == HttpStatus.TOO_MANY_REQUESTS.value(),
        )
    } catch (e: ResourceAccessException) {
        ActionResult(false, "Connection error: ${e.message?.take(300)}", retryable = true)
    } catch (e: Exception) {
        ActionResult(false, "${e.javaClass.simpleName}: ${e.message?.take(300)}")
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

    /** Fills in `{{report.title}}` and the like as plain text. */
    fun render(template: String, vars: Map<String, String>): String =
        placeholder.replace(template) { vars[it.groupValues[1]].orEmpty() }

    fun render(template: String, vars: Map<String, String>, jsonEscape: Boolean, json: JsonMapper): String =
        placeholder.replace(template) { m ->
            val value = vars[m.groupValues[1]].orEmpty()
            if (jsonEscape) json.writeValueAsString(value).let { it.substring(1, it.length - 1) } else value
        }
}
