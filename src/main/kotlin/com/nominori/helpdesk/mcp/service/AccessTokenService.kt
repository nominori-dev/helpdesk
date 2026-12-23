package com.nominori.helpdesk.mcp.service

import com.nominori.helpdesk.mcp.dto.AccessTokenDto
import com.nominori.helpdesk.mcp.dto.AgentPrincipal
import com.nominori.helpdesk.mcp.dto.AgentScope
import com.nominori.helpdesk.mcp.dto.IssuedTokenDto
import com.nominori.helpdesk.mcp.dto.PersonalTokenRequest
import com.nominori.helpdesk.mcp.dto.toDto
import com.nominori.helpdesk.mcp.model.AccessToken
import com.nominori.helpdesk.mcp.model.AccessTokenKind
import com.nominori.helpdesk.mcp.model.OAuthClient
import com.nominori.helpdesk.mcp.repository.AccessTokenRepository
import com.nominori.helpdesk.mcp.repository.OAuthClientRepository
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.security.dto.UserDto
import com.nominori.helpdesk.security.event.PasswordChangedEvent
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.HexFormat

/** Tokens issued by the OAuth flow. */
data class OAuthTokens(val accessToken: String, val refreshToken: String, val expiresIn: Long, val scope: String)

/** An OAuth error answered as `{"error": code, "error_description": ...}` (RFC 6749 §5.2). */
class OAuthException(val code: String, message: String, val status: Int = 400) : RuntimeException(message)

/**
 * Access tokens of agents (ADR-0011): personal tokens created in the web UI and grants of the browser sign-in flow.
 * Every request re-checks the user: a disabled user's tokens stop working, and scopes their role lost are dropped.
 */
@Service
class AccessTokenService(
    private val tokens: AccessTokenRepository,
    private val clients: OAuthClientRepository,
    private val users: UserService,
    private val projects: ProjectService,
) {
    private val random = SecureRandom()

    fun scopesFor(role: Role): List<AgentScope> = AgentScope.entries.filter { role in it.roles }

    @Transactional
    fun createPersonal(username: String, req: PersonalTokenRequest): IssuedTokenDto {
        val user = user(username)
        require(tokens.countByUserId(user.id) < MAX_TOKENS_PER_USER) { "Too many tokens; revoke unused ones first" }
        val scopes = grantable(user, req.scopes.orEmpty())
        val raw = newToken(PERSONAL_PREFIX)
        val row = AccessToken(
            userId = user.id, name = req.name!!.trim(), kind = AccessTokenKind.PERSONAL, tokenHash = hash(raw),
            tokenHint = raw.take(HINT_LENGTH), scopes = AgentScope.format(scopes), projectIds = projectList(req.projectIds),
            expiresAt = req.expiresInDays?.let { Instant.now().plus(Duration.ofDays(it.toLong())) },
        )
        return IssuedTokenDto(raw, tokens.save(row).toDto())
    }

    @Transactional(readOnly = true)
    fun list(username: String): List<AccessTokenDto> = tokens.findAllByUserIdOrderByCreatedAtDesc(user(username).id).map { it.toDto() }

    @Transactional
    fun revoke(username: String, id: Long) {
        val row = tokens.findById(id).orElse(null)?.takeIf { it.userId == user(username).id }
            ?: throw NoSuchElementException("Token not found")
        tokens.delete(row)
    }

    /** The principal of a bearer token, or null when it is unknown, expired or its user is disabled. */
    @Transactional
    fun authenticate(raw: String): AgentPrincipal? {
        val row = tokens.findByTokenHash(hash(raw.trim())) ?: return null
        val now = Instant.now()
        if (row.expiresAt?.isBefore(now) == true) return null
        val user = runCatching { users.get(row.userId) }.getOrNull()?.takeIf { it.enabled } ?: return null
        if (row.lastUsedAt == null || row.lastUsedAt!!.isBefore(now.minusSeconds(60))) tokens.touch(row.id!!, now)
        val scopes = AgentScope.parse(row.scopes).filter { user.role in it.roles }.toSet()
        return AgentPrincipal(row.id!!, user.id, user.username, user.role, scopes, row.projectIdSet(), row.name)
    }

    /** Scopes [user] may grant from [requested]; at least one, all known and within the user's role. */
    fun grantable(user: UserDto, requested: Collection<String>): Set<AgentScope> {
        val scopes = requested.map { AgentScope.of(it.trim()) ?: throw IllegalArgumentException("Unknown scope: $it") }.toSet()
        require(scopes.isNotEmpty()) { "Choose at least one scope" }
        scopes.firstOrNull { user.role !in it.roles }?.let { throw IllegalArgumentException("Your role cannot grant ${it.value}") }
        return scopes
    }

    /** Validates project ids; null stays null (every project). */
    fun projectList(ids: List<Long>?): String? {
        if (ids == null) return null
        require(ids.isNotEmpty()) { "Choose at least one project, or all projects" }
        ids.forEach { requireNotNull(projects.get(it)) { "Project $it not found" } }
        return ids.distinct().sorted().joinToString(",")
    }

    // --- OAuth grants -----------------------------------------------------------------------------------------

    /** Creates the grant of an approved sign-in and its first token pair. */
    @Transactional
    fun issueGrant(userId: Long, client: OAuthClient, scopes: Set<AgentScope>, projectIds: String?): OAuthTokens {
        val access = newToken(ACCESS_PREFIX)
        val refresh = newToken(REFRESH_PREFIX)
        val now = Instant.now()
        client.lastUsedAt = now
        tokens.save(
            AccessToken(
                userId = userId, name = client.clientName, kind = AccessTokenKind.OAUTH, clientId = client.id,
                tokenHash = hash(access), tokenHint = access.take(HINT_LENGTH), scopes = AgentScope.format(scopes),
                projectIds = projectIds, expiresAt = now.plus(ACCESS_TTL), refreshHash = hash(refresh),
                refreshExpiresAt = now.plus(REFRESH_TTL),
            ),
        )
        return OAuthTokens(access, refresh, ACCESS_TTL.seconds, AgentScope.format(scopes))
    }

    /**
     * Rotates a grant's tokens. A refresh token that was already rotated away revokes the whole grant: someone else
     * holds a copy (OAuth 2.1 refresh token reuse detection).
     */
    @Transactional(noRollbackFor = [OAuthException::class])
    fun refresh(client: OAuthClient, raw: String): OAuthTokens {
        val h = hash(raw.trim())
        val now = Instant.now()
        val row = tokens.findByRefreshHash(h)
        if (row == null) {
            tokens.findByPreviousRefreshHash(h)?.let { tokens.delete(it) }
            throw OAuthException("invalid_grant", "Unknown or reused refresh token")
        }
        if (row.clientId != client.id) throw OAuthException("invalid_grant", "Refresh token of another client")
        if (row.refreshExpiresAt?.isBefore(now) == true) {
            tokens.delete(row)
            throw OAuthException("invalid_grant", "Refresh token expired")
        }
        val user = runCatching { users.get(row.userId) }.getOrNull()?.takeIf { it.enabled }
            ?: throw OAuthException("invalid_grant", "User is disabled")
        val access = newToken(ACCESS_PREFIX)
        val refresh = newToken(REFRESH_PREFIX)
        client.lastUsedAt = now
        row.tokenHash = hash(access)
        row.tokenHint = access.take(HINT_LENGTH)
        row.expiresAt = now.plus(ACCESS_TTL)
        row.previousRefreshHash = h
        row.refreshHash = hash(refresh)
        row.refreshExpiresAt = now.plus(REFRESH_TTL)
        val scopes = AgentScope.parse(row.scopes).filter { user.role in it.roles }
        return OAuthTokens(access, refresh, ACCESS_TTL.seconds, AgentScope.format(scopes))
    }

    /** RFC 7009: revokes the grant an access or refresh token belongs to; unknown tokens are ignored. */
    @Transactional
    fun revokeRaw(raw: String) {
        val h = hash(raw.trim())
        (tokens.findByTokenHash(h) ?: tokens.findByRefreshHash(h))?.let { tokens.delete(it) }
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    @Transactional
    fun cleanUp() {
        tokens.deleteExpired(Instant.now())
        clients.deleteUnused(Instant.now().minus(ABANDONED_CLIENT_TTL), Instant.now().minus(UNUSED_CLIENT_TTL))
    }

    /** Whoever knew the old password may have created tokens: a new password ends all agent access of the user. */
    @EventListener
    @Transactional
    fun onPasswordChanged(e: PasswordChangedEvent) {
        tokens.deleteByUser(e.userId)
    }

    private fun user(username: String) = users.findByUsername(username) ?: throw NoSuchElementException("User not found")

    private fun newToken(prefix: String) =
        prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

    companion object {
        const val PERSONAL_PREFIX = "hdp_"
        const val ACCESS_PREFIX = "hda_"
        const val REFRESH_PREFIX = "hdr_"
        const val HINT_LENGTH = 10
        const val MAX_TOKENS_PER_USER = 50
        val ACCESS_TTL: Duration = Duration.ofHours(1)
        val REFRESH_TTL: Duration = Duration.ofDays(30)
        val ABANDONED_CLIENT_TTL: Duration = Duration.ofDays(1)
        val UNUSED_CLIENT_TTL: Duration = Duration.ofDays(365)

        fun hash(token: String): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))
    }
}
