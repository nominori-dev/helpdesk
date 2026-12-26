package com.nominori.helpdesk.plugin.dto

import com.fasterxml.jackson.annotation.JsonValue
import com.nominori.helpdesk.connection.dto.FieldSpec
import tools.jackson.core.JacksonException
import tools.jackson.databind.DatabindException
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.jacksonMapperBuilder
import java.net.URI
import java.security.MessageDigest
import java.util.HexFormat

/** What a plugin may do through the plugin API; the admin sees and approves the list. */
enum class PluginPermission(@get:JsonValue val value: String) {
    PROJECTS_READ("projects:read"),
    REPORTS_READ("reports:read"),
    REPORTS_WRITE("reports:write"),
}

enum class PluginEventType(@get:JsonValue val value: String) {
    REPORT_CREATED("report.created"),
    REPORT_STATUS_CHANGED("report.status_changed"),
}

/** The places of the web UI a plugin can add to. The host draws the frame around each; the plugin fills it. */
enum class UiSlot(@get:JsonValue val value: String) {
    /** A block in the main column of a report's page. */
    REPORT_MAIN("report.main"),

    /** A block in the side column of a report's page. */
    REPORT_SIDEBAR("report.sidebar"),

    /** A tab on a project's page (admins only, like the page). */
    PROJECT_TAB("project.tab"),

    /** A page of its own, reached from the navigation's More menu and the command menu. */
    PAGE("page"),
}

/** Icons a plugin can choose from. */
enum class PluginIcon {
    PLUG, BELL, BUG, CHART, CHAT, CLOUD, CODE, DATABASE, FLAG, MAIL, SHIELD, TICKET, USERS, WRENCH;

    @get:JsonValue val value: String get() = name.lowercase()
}

data class ManifestConnection(val key: String, val label: String, val fields: List<FieldSpec> = emptyList())

data class ManifestStep(
    val key: String,
    val label: String,
    /** Key of one of the plugin's own connection types, or null when the step needs no connection. */
    val connection: String? = null,
    val fields: List<FieldSpec> = emptyList(),
)

data class ManifestUi(val key: String, val slot: UiSlot, val title: String, val adminOnly: Boolean = false)

/**
 * What a plugin adds and what it needs (ADR-0013), served by the plugin at `GET <base URL>/manifest`. Everything a
 * plugin can extend is a list here; unknown fields are rejected so that a typo never silently does nothing.
 */
data class PluginManifest(
    val apiVersion: Int,
    val key: String,
    val name: String,
    val version: String,
    val description: String = "",
    val icon: PluginIcon = PluginIcon.PLUG,
    val homepage: String? = null,
    val permissions: List<PluginPermission> = emptyList(),
    val events: List<PluginEventType> = emptyList(),
    val connections: List<ManifestConnection> = emptyList(),
    val steps: List<ManifestStep> = emptyList(),
    val ui: List<ManifestUi> = emptyList(),
) {
    fun toJson(): String = strict.writeValueAsString(this)

    /** Identifies the content an admin approved. */
    fun digest(): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(toJson().toByteArray()))

    /** `<plugin key>/<type key>` of everything pipelines and connections can refer to. */
    fun connectionRefs() = connections.map { "$key/${it.key}" }.toSet()
    fun stepRefs() = steps.map { "$key/${it.key}" }.toSet()

    companion object {
        const val API_VERSION = 1
        const val MAX_BYTES = 48 * 1024
        private const val MAX_PER_SLOT = 3
        private const val MAX_FIELDS = 20
        private val keyPattern = Regex("[a-z][a-z0-9_]{1,30}")
        private val fieldPattern = Regex("[A-Za-z][A-Za-z0-9_]{0,40}")

        private val strict: JsonMapper = jacksonMapperBuilder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build()
        private val lenient: JsonMapper = jacksonMapperBuilder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build()

        /** A manifest as a plugin serves it. Throws [IllegalArgumentException] that names what is wrong. */
        fun parse(json: String): PluginManifest {
            val manifest = try {
                strict.readValue(json, PluginManifest::class.java) ?: throw IllegalArgumentException("Invalid manifest: empty")
            } catch (e: JacksonException) {
                val at = (e as? DatabindException)?.path.orEmpty().joinToString("") { ref -> ref.propertyName?.let { ".$it" } ?: "[${ref.index}]" }
                throw IllegalArgumentException("Invalid manifest${at.ifEmpty { "" }}: ${e.originalMessage.orEmpty().lines().first().take(200)}")
            }
            manifest.validate()
            return manifest
        }

        /** A manifest approved earlier, possibly under an older version of Helpdesk. */
        fun stored(json: String): PluginManifest = lenient.readValue(json, PluginManifest::class.java)
    }

    private fun validate() {
        fun check(ok: Boolean, message: () -> String) = require(ok) { "Invalid manifest: ${message()}" }
        fun text(name: String, value: String, max: Int, blank: Boolean = false) =
            check((blank || value.isNotBlank()) && value.length <= max && value.none { it.isISOControl() }) { "$name must be plain text of 1 to $max characters" }
        fun keys(name: String, keys: List<String>, max: Int) {
            check(keys.size <= max) { "at most $max $name" }
            keys.forEach { check(keyPattern.matches(it)) { "key '${it.take(40)}' in $name must match ${keyPattern.pattern}" } }
            check(keys.distinct().size == keys.size) { "keys in $name must be unique" }
        }
        fun fields(owner: String, fields: List<FieldSpec>) {
            check(fields.size <= MAX_FIELDS) { "$owner has more than $MAX_FIELDS fields" }
            check(fields.map { it.name }.distinct().size == fields.size) { "field names of $owner must be unique" }
            fields.forEach {
                check(fieldPattern.matches(it.name)) { "field '${it.name.take(40)}' of $owner must match ${fieldPattern.pattern}" }
                text("label of $owner.${it.name}", it.label, 80)
                check(it.placeholder.length <= 200 && it.default.length <= 5_000) { "placeholder or default of $owner.${it.name} is too long" }
                check(!it.secret || it.default.isEmpty()) { "secret field $owner.${it.name} cannot have a default" }
            }
        }

        check(apiVersion == API_VERSION) { "apiVersion must be $API_VERSION" }
        check(keyPattern.matches(key)) { "key must match ${keyPattern.pattern}" }
        text("name", name, 60)
        text("version", version, 30)
        text("description", description, 300, blank = true)
        homepage?.let { check(isHttpUrl(it)) { "homepage must be an http(s) URL" } }
        check(events.isEmpty() || PluginPermission.REPORTS_READ in permissions) { "events need the permission reports:read" }

        keys("connections", connections.map { it.key }, 5)
        connections.forEach { text("label of connection ${it.key}", it.label, 60); fields(it.key, it.fields) }
        keys("steps", steps.map { it.key }, 10)
        steps.forEach { step ->
            text("label of step ${step.key}", step.label, 60)
            fields(step.key, step.fields)
            check(step.fields.none { it.secret }) { "step ${step.key} cannot have secret fields; put secrets into a connection" }
            check(step.connection == null || connections.any { it.key == step.connection }) { "step ${step.key} needs unknown connection '${step.connection?.take(40)}'" }
        }
        keys("ui", ui.map { it.key }, UiSlot.entries.size * MAX_PER_SLOT)
        ui.forEach { text("title of ui ${it.key}", it.title, 40) }
        ui.groupBy { it.slot }.forEach { (slot, items) -> check(items.size <= MAX_PER_SLOT) { "at most $MAX_PER_SLOT ui entries in ${slot.value}" } }
    }
}

/** An absolute http(s) URL with a host and no credentials, short enough to store. */
fun isHttpUrl(url: String): Boolean = url.length <= 500 && runCatching {
    val uri = URI(url)
    uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
}.getOrDefault(false)
