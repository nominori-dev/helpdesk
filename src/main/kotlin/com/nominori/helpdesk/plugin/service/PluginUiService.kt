package com.nominori.helpdesk.plugin.service

import com.nominori.helpdesk.plugin.client.PluginCallException
import com.nominori.helpdesk.plugin.dto.ManifestUi
import com.nominori.helpdesk.plugin.dto.PluginToastDto
import com.nominori.helpdesk.plugin.dto.PluginToastTone
import com.nominori.helpdesk.plugin.dto.PluginUiDto
import com.nominori.helpdesk.plugin.dto.PluginUiRequest
import com.nominori.helpdesk.plugin.dto.PluginViewDto
import com.nominori.helpdesk.plugin.dto.UiSlot
import com.nominori.helpdesk.plugin.ui.UiCatalog
import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.security.dto.UserDto
import com.nominori.helpdesk.security.model.Role
import org.springframework.stereotype.Service
import tools.jackson.databind.JsonNode
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

/** Views of plugins in the web UI: fetched and checked here, so the browser never talks to a plugin. */
@Service
class PluginUiService(private val registry: PluginRegistry, private val reports: ReportService, private val projects: ProjectService) {
    private val running = ConcurrentHashMap<String, Semaphore>()

    fun contributions(user: UserDto): List<PluginUiDto> = registry.enabled().flatMap { plugin ->
        plugin.manifest.ui.filter { visible(it, user) }.map {
            PluginUiDto(plugin.key, plugin.manifest.name, plugin.manifest.icon, it.key, it.slot, it.title, plugin.projectIds?.sorted())
        }
    }

    private fun visible(ui: ManifestUi, user: UserDto) = user.role == Role.ADMIN || !(ui.adminOnly || ui.slot == UiSlot.PROJECT_TAB)

    /** Throws [NoSuchElementException] for anything the user or the plugin may not see, [PluginCallException] when the plugin fails. */
    fun render(pluginKey: String, uiKey: String, user: UserDto, req: PluginUiRequest): PluginViewDto {
        val plugin = registry.find(pluginKey)?.takeIf { it.enabled } ?: throw NoSuchElementException("Plugin not found")
        val ui = plugin.manifest.ui.find { it.key == uiKey && visible(it, user) } ?: throw NoSuchElementException("Plugin not found")
        require((req.action?.length ?: 0) <= 61 && (req.values?.size ?: 0) <= 50) { "Invalid action" }
        val report = if (ui.slot == UiSlot.REPORT_MAIN || ui.slot == UiSlot.REPORT_SIDEBAR) {
            reports.detail(requireNotNull(req.reportId) { "reportId is required" })?.takeIf { plugin.allows(it.project.id) } ?: throw NoSuchElementException("Report not found")
        } else null
        val project: ProjectDto? = report?.project ?: if (ui.slot == UiSlot.PROJECT_TAB) {
            projects.get(requireNotNull(req.projectId) { "projectId is required" })?.takeIf { plugin.allows(it.id) } ?: throw NoSuchElementException("Project not found")
        } else null
        val body = mapOf(
            "slot" to ui.slot.value,
            "user" to mapOf("id" to user.id, "username" to user.username, "role" to user.role.name),
            "language" to (req.language?.take(10) ?: "en"),
            "report" to report?.let { mapOf("id" to it.id) },
            "project" to project?.let { mapOf("id" to it.id, "name" to it.name) },
            "action" to req.action?.let { mapOf("name" to it, "values" to req.values.orEmpty()) },
        )
        // a slow plugin must not use up the threads that serve everyone else
        val slots = running.computeIfAbsent(pluginKey) { Semaphore(MAX_PARALLEL) }
        if (!slots.tryAcquire()) throw PluginCallException("The plugin is busy", retryable = true)
        try {
            return registry.call(plugin, "/ui/$uiKey", body, TIMEOUT, ::read)
        } finally {
            slots.release()
        }
    }

    private fun read(answer: JsonNode?): PluginViewDto {
        require(answer != null && answer.isObject) { "expected { view, toast }" }
        val toast = answer.path("toast").takeIf { it.isObject }?.let { t ->
            val message = t.path("message").takeIf { it.isString }?.asString().orEmpty()
            require(message.isNotBlank() && message.length <= 200) { "toast.message must be a text of 1 to 200 characters" }
            val tone = t.path("tone").takeIf { it.isString }?.asString() ?: "success"
            PluginToastDto(message, requireNotNull(PluginToastTone.entries.find { it.name.lowercase() == tone }) { "toast.tone must be success, info or danger" })
        }
        return PluginViewDto(UiCatalog.validate(answer.path("view")), toast)
    }

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(10)
        const val MAX_PARALLEL = 8
    }
}
