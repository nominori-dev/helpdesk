package com.nominori.helpdesk.plugin.service

import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.crypto.service.SecretCipher
import com.nominori.helpdesk.pipeline.extension.PluginStepUsage
import com.nominori.helpdesk.plugin.client.PluginCallException
import com.nominori.helpdesk.plugin.client.PluginClient
import com.nominori.helpdesk.plugin.dto.PluginCredentialsDto
import com.nominori.helpdesk.plugin.dto.PluginDto
import com.nominori.helpdesk.plugin.dto.PluginManifest
import com.nominori.helpdesk.plugin.dto.PluginPreviewDto
import com.nominori.helpdesk.plugin.dto.PluginPrincipal
import com.nominori.helpdesk.plugin.dto.isHttpUrl
import com.nominori.helpdesk.plugin.model.Plugin
import com.nominori.helpdesk.plugin.repository.PluginRepository
import com.nominori.helpdesk.project.service.ProjectService
import org.springframework.stereotype.Service
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import java.util.HexFormat

/**
 * Installing and changing plugins (ADR-0013). What an admin approves is a manifest, named by its digest: when the plugin
 * serves another one in the meantime, nothing is installed. No transaction is open during calls to plugins.
 */
@Service
class PluginService(
    private val plugins: PluginRepository,
    private val client: PluginClient,
    private val cipher: SecretCipher,
    private val projects: ProjectService,
    private val connections: ConnectionService,
    private val steps: PluginStepUsage,
) {
    private val random = SecureRandom()

    fun list(): List<PluginDto> = plugins.findAll().map(::toDto).sortedBy { it.manifest.name.lowercase() }

    /** Reads the manifest of the plugin at [url]. Throws [IllegalArgumentException] when there is none or it is invalid. */
    fun preview(url: String): PluginPreviewDto {
        val baseUrl = url.trim().trimEnd('/')
        require(isHttpUrl(baseUrl) && URI(baseUrl).let { it.query == null && it.fragment == null }) { "Enter the plugin's http(s) address, without a query" }
        val body = try {
            client.get(baseUrl, "/manifest", Duration.ofSeconds(10), PluginManifest.MAX_BYTES)
        } catch (e: PluginCallException) {
            throw IllegalArgumentException(e.message)
        }
        val manifest = PluginManifest.parse(body)
        return PluginPreviewDto(baseUrl, manifest, manifest.digest())
    }

    fun install(url: String, digest: String, projectIds: List<Long>?): PluginCredentialsDto {
        val approved = approved(url, digest)
        check(plugins.findByKey(approved.manifest.key) == null) { "The plugin ${approved.manifest.key} is already installed" }
        val token = newToken()
        val secret = newSecret()
        val plugin = plugins.save(
            Plugin(
                key = approved.manifest.key, baseUrl = approved.baseUrl, manifest = approved.manifest.toJson(), projectIds = projects(projectIds),
                tokenHash = hash(token), tokenHint = token.take(HINT_LENGTH), signingSecret = cipher.encrypt(secret),
            )
        )
        return PluginCredentialsDto(toDto(plugin), token, secret)
    }

    /** Takes over the plugin's current manifest and address, keeping its credentials, projects and everything built with it. */
    fun update(key: String, url: String, digest: String): PluginDto {
        val plugin = find(key)
        val approved = approved(url, digest)
        check(approved.manifest.key == key) { "The address belongs to another plugin: ${approved.manifest.key}" }
        val missing = usedTypes(key) - approved.manifest.connectionRefs() - approved.manifest.stepRefs()
        check(missing.isEmpty()) { "The new version no longer has types that are in use: ${missing.sorted().joinToString()}" }
        plugin.manifest = approved.manifest.toJson()
        plugin.baseUrl = approved.baseUrl
        plugin.lastError = null
        plugin.lastErrorAt = null
        return toDto(plugins.save(plugin))
    }

    fun configure(key: String, enabled: Boolean, projectIds: List<Long>?): PluginDto {
        val plugin = find(key)
        plugin.enabled = enabled
        plugin.projectIds = projects(projectIds)
        return toDto(plugins.save(plugin))
    }

    /** New token and signing secret; the old ones stop working at once. */
    fun rotate(key: String): PluginCredentialsDto {
        val plugin = find(key)
        val token = newToken()
        val secret = newSecret()
        plugin.tokenHash = hash(token)
        plugin.tokenHint = token.take(HINT_LENGTH)
        plugin.signingSecret = cipher.encrypt(secret)
        return PluginCredentialsDto(toDto(plugins.save(plugin)), token, secret)
    }

    fun uninstall(key: String) {
        val plugin = find(key)
        val used = usedTypes(key)
        check(used.isEmpty()) { "Connections or pipeline steps still use the plugin: ${used.sorted().joinToString()}" }
        plugins.delete(plugin)
    }

    /** The enabled plugin a token belongs to. */
    fun authenticate(token: String): PluginPrincipal? {
        if (!token.startsWith(TOKEN_PREFIX)) return null
        val plugin = plugins.findByTokenHash(hash(token))?.takeIf { it.enabled } ?: return null
        val manifest = PluginManifest.stored(plugin.manifest)
        return PluginPrincipal(plugin.key, manifest.name, manifest.permissions, plugin.projectIdSet())
    }

    private fun approved(url: String, digest: String): PluginPreviewDto =
        preview(url).also { check(it.digest == digest) { "The plugin changed since you reviewed it. Review it again." } }

    private fun usedTypes(key: String): Set<String> =
        (connections.pluginTypesInUse() + steps.pluginStepsInUse()).filter { it.startsWith("$key/") }.toSet()

    private fun projects(ids: List<Long>?): String? {
        if (ids == null) return null
        require(ids.isNotEmpty()) { "Choose at least one project" }
        require(projects.list().map { it.id }.containsAll(ids)) { "Unknown project" }
        return ids.distinct().sorted().joinToString(",").also { require(it.length <= 2000) { "Too many projects; allow all projects instead" } }
    }

    private fun find(key: String) = plugins.findByKey(key) ?: throw NoSuchElementException("Plugin not found")

    private fun toDto(p: Plugin) = PluginDto(
        p.key, p.baseUrl, PluginManifest.stored(p.manifest), p.enabled, p.projectIdSet()?.sorted(), p.tokenHint, p.installedAt, p.lastError, p.lastErrorAt,
    )

    private fun newToken() = TOKEN_PREFIX + randomText()
    private fun newSecret() = "hds_" + randomText()
    private fun randomText() = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
    private fun hash(token: String) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))

    private companion object {
        const val TOKEN_PREFIX = "hdx_"
        const val HINT_LENGTH = 9
    }
}
