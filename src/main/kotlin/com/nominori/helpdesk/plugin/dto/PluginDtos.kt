package com.nominori.helpdesk.plugin.dto

import com.nominori.helpdesk.report.dto.ReportSource
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.Severity
import com.nominori.helpdesk.report.dto.WorkflowStatus
import java.security.Principal
import java.time.Instant

// --- Internal API ----------------------------------------------------------------------------------------------------

data class PluginDto(
    val key: String,
    val baseUrl: String,
    val manifest: PluginManifest,
    val enabled: Boolean,
    /** Projects the plugin may work in; null means every project, also later ones. */
    val projectIds: List<Long>?,
    val tokenHint: String,
    val installedAt: Instant,
    /** Why the last call to the plugin failed; null when it worked. */
    val lastError: String?,
    val lastErrorAt: Instant?,
)

/** What a plugin at an address asks for. [digest] names exactly this manifest when it is approved. */
data class PluginPreviewDto(val baseUrl: String, val manifest: PluginManifest, val digest: String)

/** Shown once: [token] authenticates the plugin, [signingSecret] lets it check that calls come from Helpdesk. */
data class PluginCredentialsDto(val plugin: PluginDto, val token: String, val signingSecret: String)

/** A plugin's place in the UI, for the signed-in user. */
data class PluginUiDto(
    val plugin: String,
    val pluginName: String,
    val icon: PluginIcon,
    val key: String,
    val slot: UiSlot,
    val title: String,
    val projectIds: List<Long>?,
)

/** Asks a plugin for its view, or tells it about an [action] taken in it. */
data class PluginUiRequest(
    val reportId: Long? = null,
    val projectId: Long? = null,
    val action: String? = null,
    val values: Map<String, String>? = null,
    val language: String? = null,
)

data class PluginToastDto(val message: String, val tone: PluginToastTone)

enum class PluginToastTone { SUCCESS, INFO, DANGER }

/** [view] is a tree of components, checked against the catalog in `docs/reference/plugin-ui.json`. */
data class PluginViewDto(val view: Map<String, Any>, val toast: PluginToastDto?)

// --- Plugin API (versioned; only add fields) -------------------------------------------------------------------------

/** The plugin that sent a request to the plugin API. */
class PluginPrincipal(val key: String, val displayName: String, val permissions: List<PluginPermission>, val projectIds: Set<Long>?) : Principal {
    override fun getName(): String = key
    fun allows(projectId: Long) = projectIds == null || projectId in projectIds
}

data class PluginSelf(val key: String, val name: String, val permissions: List<PluginPermission>, /** Null means every project. */ val projectIds: Set<Long>?)

data class PluginProject(val id: Long, val name: String)

/** Personal data in the text is replaced, as in everything that leaves Helpdesk. */
data class PluginReport(
    val id: Long,
    val projectId: Long,
    val project: String,
    val title: String,
    val severity: Severity,
    /** State of the pipeline run. */
    val status: ReportStatus,
    /** Column of the board. */
    val workflowStatus: WorkflowStatus,
    val source: ReportSource,
    val receivedAt: Instant,
)

data class PluginReportDetail(
    val id: Long,
    val projectId: Long,
    val project: String,
    val title: String,
    val severity: Severity,
    val status: ReportStatus,
    val workflowStatus: WorkflowStatus,
    val source: ReportSource,
    val receivedAt: Instant,
    val description: String,
    val appVersion: String?,
    val os: String,
    val stackTrace: String,
    val reproSteps: String,
    /** Markdown. */
    val summary: String,
)

data class PluginReportCreated(val id: Long)
