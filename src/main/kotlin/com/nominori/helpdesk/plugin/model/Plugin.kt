package com.nominori.helpdesk.plugin.model

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** An installed plugin (ADR-0013): an external service, with the manifest an admin approved. */
@Entity
@Table(name = "plugin")
class Plugin(
    @Column(name = "plugin_key", nullable = false, unique = true)
    var key: String,
    @Column(name = "base_url", nullable = false)
    var baseUrl: String,
    @Column(columnDefinition = "TEXT", nullable = false)
    var manifest: String,
    /** Comma-separated ids of the projects the plugin may work in; null means every project. */
    @Column(name = "project_ids")
    var projectIds: String?,
    /** SHA-256 of the token the plugin sends to the plugin API. */
    @Column(name = "token_hash", nullable = false, unique = true)
    var tokenHash: String,
    @Column(name = "token_hint", nullable = false)
    var tokenHint: String,
    /** Encrypted key of the signatures on calls to the plugin. */
    @Column(name = "signing_secret", nullable = false)
    var signingSecret: String,
    var enabled: Boolean = true,
    @Column(name = "installed_at", nullable = false)
    val installedAt: Instant = Instant.now(),
    /** Why the last call failed; null when it succeeded. */
    @Column(name = "last_error")
    var lastError: String? = null,
    @Column(name = "last_error_at")
    var lastErrorAt: Instant? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) {
    fun projectIdSet(): Set<Long>? = projectIds?.split(',')?.mapNotNull { it.trim().toLongOrNull() }?.toSet()
}
