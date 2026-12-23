package com.nominori.helpdesk.mcp.model

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** An OAuth client registered dynamically by an MCP client (RFC 7591). Public client: no secret, PKCE required. */
@Entity
@Table(name = "oauth_client")
class OAuthClient(
    @Column(name = "client_id", nullable = false, unique = true)
    var clientId: String,
    @Column(name = "client_name", nullable = false)
    var clientName: String,
    /** Registered redirect URIs, one per line. */
    @Column(name = "redirect_uris", nullable = false, columnDefinition = "TEXT")
    var redirectUris: String,
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.now(),
    /** Last time a grant of this client was issued or refreshed; null when it never got one. */
    @Column(name = "last_used_at")
    var lastUsedAt: Instant? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) {
    fun redirectUriList(): List<String> = redirectUris.lines().filter { it.isNotBlank() }
}

enum class AccessTokenKind {
    /** Created by the user in the web UI and pasted into an agent's configuration. */
    PERSONAL,

    /** Granted through the browser sign-in flow (OAuth authorization code with PKCE); refreshable. */
    OAUTH,
}

/**
 * Access a user granted to an agent (ADR-0011): the agent acts as [userId], limited to [scopes] and, when set, to
 * [projectIds]. Only hashes of the tokens are stored.
 */
@Entity
@Table(name = "access_token")
class AccessToken(
    /** Plain id so this slice does not depend on the security slice's entities. */
    @Column(name = "user_id", nullable = false)
    var userId: Long,
    @Column(nullable = false)
    var name: String,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var kind: AccessTokenKind,
    /** OAuth grants: the [OAuthClient] row id. */
    @Column(name = "client_id")
    var clientId: Long? = null,
    @Column(name = "token_hash", nullable = false, unique = true)
    var tokenHash: String,
    /** First characters of the token, to recognise it in the list. */
    @Column(name = "token_hint", nullable = false)
    var tokenHint: String,
    /** Space-separated scope values. */
    @Column(nullable = false)
    var scopes: String,
    /** Comma-separated project ids; null means every project. */
    @Column(name = "project_ids")
    var projectIds: String? = null,
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.now(),
    @Column(name = "expires_at")
    var expiresAt: Instant? = null,
    @Column(name = "last_used_at")
    var lastUsedAt: Instant? = null,
    @Column(name = "refresh_hash", unique = true)
    var refreshHash: String? = null,
    /** The refresh token replaced by the last rotation: presenting it again revokes the grant. */
    @Column(name = "previous_refresh_hash")
    var previousRefreshHash: String? = null,
    @Column(name = "refresh_expires_at")
    var refreshExpiresAt: Instant? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) {
    fun projectIdSet(): Set<Long>? = projectIds?.split(',')?.mapNotNull { it.trim().toLongOrNull() }?.toSet()
}
