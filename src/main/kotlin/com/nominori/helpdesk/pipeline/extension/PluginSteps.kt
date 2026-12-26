package com.nominori.helpdesk.pipeline.extension

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.FieldSpec

/** A pipeline action an installed plugin adds. [ref] is `<plugin key>/<step key>`. */
data class PluginStepType(
    val ref: String,
    val label: String,
    /** Plugin connection type the step needs, or null when it needs no connection. */
    val connectionType: String?,
    val fields: List<FieldSpec>,
    /** Projects the plugin may work in; null means every project. */
    val projectIds: Set<Long>?,
)

/** One attempt to run a plugin step. All report text in [vars] is anonymised, as for every other action. */
data class PluginStepRun(
    val projectId: Long,
    /** The same for every attempt of a step for a report, so a plugin can recognise a repeated call. */
    val idempotencyKey: String,
    val test: Boolean,
    val vars: Map<String, String>,
    val connection: Map<String, String>?,
    /** Template variables such as `{{report.title}}` are already filled in. */
    val config: Map<String, String>,
)

/**
 * Pipeline actions of installed plugins (ADR-0013), defined here so `pipeline` does not depend on `plugin`.
 * Implemented by the plugin slice.
 */
interface PluginStepGateway {
    /** Actions of enabled plugins, for new steps. */
    fun stepTypes(): List<PluginStepType>

    /** Also answers for disabled plugins, so that their steps can still be listed and edited. */
    fun stepType(ref: String): PluginStepType?

    /** Runs the step in the plugin. Never throws; transient failures are marked retryable. */
    fun execute(ref: String, run: PluginStepRun): ActionResult
}

/** Tells the plugin slice which plugin actions pipelines use. Implemented by the pipeline slice. */
interface PluginStepUsage {
    fun pluginStepsInUse(): Set<String>
}
