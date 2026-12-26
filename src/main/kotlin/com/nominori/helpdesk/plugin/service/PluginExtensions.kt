package com.nominori.helpdesk.plugin.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.ConnectionTypeDto
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.provider.ConnectionProvider
import com.nominori.helpdesk.connection.provider.PluginConnectionGateway
import com.nominori.helpdesk.pipeline.extension.PluginStepGateway
import com.nominori.helpdesk.pipeline.extension.PluginStepRun
import com.nominori.helpdesk.pipeline.extension.PluginStepType
import com.nominori.helpdesk.plugin.client.PluginCallException
import com.nominori.helpdesk.plugin.dto.ManifestStep
import com.nominori.helpdesk.plugin.dto.isHttpUrl
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import java.time.Duration

/** Connection types and pipeline actions of installed plugins, as the connection and pipeline slices see them. */
@Component
class PluginExtensions(private val registry: PluginRegistry) : PluginConnectionGateway, PluginStepGateway {

    override fun types(): List<ConnectionTypeDto> = registry.enabled().flatMap { plugin ->
        plugin.manifest.connections.map {
            ConnectionTypeDto(ConnectionType.PLUGIN, it.label, it.fields, "${plugin.key}/${it.key}", plugin.manifest.name)
        }
    }

    override fun provider(pluginType: String): ConnectionProvider? {
        val (plugin, key) = registry.byRef(pluginType) ?: return null
        val spec = plugin.manifest.connections.find { it.key == key } ?: return null
        return object : ConnectionProvider {
            override val type = ConnectionType.PLUGIN
            override val fields: List<FieldSpec> = spec.fields

            override fun summary(values: Map<String, String>): String =
                fields.firstOrNull { !it.secret && !it.multiline }?.let { values[it.name] }.orEmpty().ifBlank { spec.label }

            override fun test(values: Map<String, String>): ActionResult =
                result { registry.call(plugin, "/connections/$key/test", mapOf("values" to declared(fields, values)), ACTION_TIMEOUT, ::read) }
        }
    }

    override fun stepTypes(): List<PluginStepType> =
        registry.enabled().flatMap { plugin -> plugin.manifest.steps.map { stepType(plugin, it) } }

    override fun stepType(ref: String): PluginStepType? {
        val (plugin, key) = registry.byRef(ref) ?: return null
        return plugin.manifest.steps.find { it.key == key }?.let { stepType(plugin, it) }
    }

    private fun stepType(plugin: InstalledPlugin, step: ManifestStep) = PluginStepType(
        "${plugin.key}/${step.key}", step.label, step.connection?.let { "${plugin.key}/$it" }, step.fields, plugin.projectIds,
    )

    override fun execute(ref: String, run: PluginStepRun): ActionResult = result {
        val (plugin, key) = registry.byRef(ref) ?: throw PluginCallException("The plugin is not installed")
        val step = plugin.manifest.steps.find { it.key == key } ?: throw PluginCallException("The plugin no longer has this action")
        if (!plugin.allows(run.projectId)) throw PluginCallException("The plugin has no access to this project")
        val connection = step.connection?.let { type ->
            declared(plugin.manifest.connections.first { it.key == type }.fields, run.connection ?: throw PluginCallException("No connection selected for this step"))
        }
        val body = mapOf(
            "idempotencyKey" to run.idempotencyKey,
            "test" to run.test,
            "report" to run.vars.filterKeys { it.startsWith("report.") }.entries.associate { (k, v) -> camel(k.removePrefix("report.")) to v } +
                mapOf("id" to run.vars["report.id"]?.toLongOrNull(), "projectId" to run.projectId),
            "summary" to run.vars["summary"].orEmpty(),
            // issue URLs of the steps that ran before, by action
            "links" to run.vars.filterKeys { it.startsWith("steps.") }.entries.associate { (k, v) -> k.removePrefix("steps.").removeSuffix(".url") to v },
            "connection" to connection,
            "config" to declared(step.fields, run.config),
        )
        registry.call(plugin, "/steps/$key", body, ACTION_TIMEOUT, ::read)
    }

    /** Only what the manifest declares today; anything else may have been meant for an older version. */
    private fun declared(fields: List<FieldSpec>, values: Map<String, String>) = fields.associate { it.name to values[it.name].orEmpty() }

    private fun camel(name: String) = name.split('_').mapIndexed { i, part -> if (i == 0) part else part.replaceFirstChar(Char::uppercase) }.joinToString("")

    private fun read(answer: JsonNode?): ActionResult {
        require(answer != null && answer.path("success").isBoolean) { "expected { success, message }" }
        val message = answer.path("message").takeIf { it.isString }?.asString().orEmpty()
        val url = answer.path("url").takeIf { it.isString }?.asString()?.takeIf(::isHttpUrl)
        val success = answer.path("success").asBoolean()
        return ActionResult(success, message.take(1000).ifBlank { if (success) "Done" else "Failed" }, url, !success && answer.path("retryable").asBoolean(false))
    }

    private fun result(call: () -> ActionResult): ActionResult = try {
        call()
    } catch (e: PluginCallException) {
        ActionResult(false, e.message ?: "The plugin failed", retryable = e.retryable)
    }

    private companion object {
        val ACTION_TIMEOUT: Duration = Duration.ofSeconds(30)
    }
}
