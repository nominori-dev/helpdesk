package com.nominori.helpdesk.connection.dto

import com.nominori.helpdesk.connection.model.ConnectionType

/** Describes one configuration field; the UI builds forms from these. */
data class FieldSpec(
    val name: String,
    val label: String,
    val secret: Boolean = false,
    val required: Boolean = true,
    val multiline: Boolean = false,
    val placeholder: String = "",
    val default: String = "",
)

/**
 * Outcome of an action or connection test. [retryable] marks a transient failure (network error, timeout,
 * HTTP 5xx or 429) that the pipeline may retry; other failures are permanent.
 */
data class ActionResult(
    val success: Boolean,
    val message: String,
    val url: String? = null,
    val retryable: Boolean = false,
    /** The external issue an action created, when it created one (used for two-way status sync). */
    val externalRef: ExternalIssueRef? = null,
)

/** An issue in an external tracker: GitHub `owner/repo` + number, or GitLab project id/path + iid. */
data class ExternalIssueRef(val project: String, val number: Long)

/** Secret values are blanked ([values] never contains them). */
data class ConnectionDto(
    val id: Long,
    val name: String,
    val type: ConnectionType,
    val description: String?,
    val summary: String,
    val values: Map<String, String>,
    /** Which plugin type this is, when [type] is PLUGIN. */
    val pluginType: String? = null,
)

data class ConnectionSaveRequest(
    val id: Long? = null,
    val name: String,
    val type: ConnectionType,
    val description: String? = null,
    /** A blank secret keeps the stored one. */
    val values: Map<String, String> = emptyMap(),
    val pluginType: String? = null,
)

/** A connection type with the fields its configuration form needs. */
data class ConnectionTypeDto(
    val type: ConnectionType,
    val label: String,
    val fields: List<FieldSpec>,
    /** Set for types that plugins add (ADR-0013), together with the plugin's name. */
    val pluginType: String? = null,
    val pluginName: String? = null,
)
