package com.nominori.helpdesk.plugin.service

import com.nominori.helpdesk.crypto.service.SecretCipher
import com.nominori.helpdesk.plugin.client.PluginCallException
import com.nominori.helpdesk.plugin.client.PluginClient
import com.nominori.helpdesk.plugin.dto.PluginManifest
import com.nominori.helpdesk.plugin.model.Plugin
import com.nominori.helpdesk.plugin.repository.PluginRepository
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import java.time.Duration
import java.time.Instant

/** An installed plugin as the rest of the slice uses it. */
class InstalledPlugin(private val row: Plugin) {
    val id: Long = row.id!!
    val key: String = row.key
    val enabled: Boolean = row.enabled
    val manifest: PluginManifest = PluginManifest.stored(row.manifest)

    /** Projects the plugin may work in; null means every project. */
    val projectIds: Set<Long>? = row.projectIdSet()
    val baseUrl: String = row.baseUrl
    val encryptedSecret: String = row.signingSecret
    val hasError: Boolean = row.lastError != null

    fun allows(projectId: Long) = projectIds == null || projectId in projectIds
}

/** Installed plugins, and the one way to call them. */
@Component
class PluginRegistry(private val plugins: PluginRepository, private val client: PluginClient, private val cipher: SecretCipher) {

    fun all(): List<InstalledPlugin> = plugins.findAll().map(::InstalledPlugin).sortedBy { it.manifest.name.lowercase() }

    fun enabled(): List<InstalledPlugin> = all().filter { it.enabled }

    fun find(key: String): InstalledPlugin? = plugins.findByKey(key)?.let(::InstalledPlugin)

    /** The plugin of a `<plugin key>/<type key>` reference, with the type key. */
    fun byRef(ref: String): Pair<InstalledPlugin, String>? = find(ref.substringBefore('/'))?.let { it to ref.substringAfter('/') }

    /**
     * Calls the plugin, has [read] check the answer, and remembers for the admin whether it worked.
     * Throws [PluginCallException], also when [read] rejects the answer with an [IllegalArgumentException].
     */
    fun <T> call(plugin: InstalledPlugin, path: String, body: Any, timeout: Duration, read: (JsonNode?) -> T): T {
        if (!plugin.enabled) throw PluginCallException("The plugin ${plugin.manifest.name} is disabled")
        try {
            val answer = client.post(plugin.baseUrl, path, cipher.decrypt(plugin.encryptedSecret), body, timeout)
            val result = try {
                read(answer)
            } catch (e: IllegalArgumentException) {
                throw PluginCallException("The plugin's answer is invalid: ${e.message}")
            }
            if (plugin.hasError) plugins.recordOutcome(plugin.id, null, null)
            return result
        } catch (e: PluginCallException) {
            plugins.recordOutcome(plugin.id, "$path: ${e.message}".take(500), Instant.now())
            throw e
        }
    }
}
