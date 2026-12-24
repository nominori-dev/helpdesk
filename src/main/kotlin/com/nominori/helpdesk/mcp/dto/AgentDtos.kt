package com.nominori.helpdesk.mcp.dto

import com.nominori.helpdesk.mcp.model.AccessToken
import com.nominori.helpdesk.mcp.model.AccessTokenKind
import com.nominori.helpdesk.security.model.Role
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.time.Instant

/**
 * What an agent may do (ADR-0011). An agent never gets more than its user: a scope only takes effect while the user's
 * role includes it ([roles]), checked on every call.
 */
enum class AgentScope(val value: String, val description: String, val roles: Set<Role>) {
    REPORTS_READ("reports:read", "Read bug reports and the projects they belong to", setOf(Role.USER, Role.ADMIN)),
    REPORTS_WRITE("reports:write", "Create bug reports and move them between workflow columns", setOf(Role.USER, Role.ADMIN)),
    TELEMETRY_READ("telemetry:read", "Read recent logs and health of monitored applications", setOf(Role.USER, Role.ADMIN)),
    LAYOUTS_WRITE("layouts:write", "Design and switch the layout of your web UI", setOf(Role.USER, Role.ADMIN)),
    ;

    companion object {
        fun of(value: String): AgentScope? = entries.firstOrNull { it.value == value }

        /** Parses a space-separated scope string; unknown values are ignored. */
        fun parse(values: String?): Set<AgentScope> =
            values.orEmpty().split(' ', ',').mapNotNull { of(it.trim()) }.toSet()

        fun format(scopes: Collection<AgentScope>) = scopes.sortedBy { it.ordinal }.joinToString(" ") { it.value }

        /** Requested when a client asks for nothing in particular: read-only. */
        val DEFAULT = setOf(REPORTS_READ, TELEMETRY_READ)
    }
}

/** The user an agent acts for, with what the token allows right now. */
data class AgentPrincipal(
    val tokenId: Long,
    val userId: Long,
    val username: String,
    val role: Role,
    /** Token scopes the user's role still includes. */
    val scopes: Set<AgentScope>,
    /** Projects the token is limited to; null means every project. */
    val projectIds: Set<Long>?,
    /** The token's name: the client's name for a browser sign-in, the chosen name for a personal token. */
    val agentName: String = "AI agent",
) {
    /** Who did something, for records such as reports: "Claude Code (alice)". */
    val label get() = "$agentName ($username)"

    fun has(scope: AgentScope) = scope in scopes
    fun canSeeProject(projectId: Long) = projectIds == null || projectId in projectIds
}

data class ScopeDto(val value: String, val description: String)

fun AgentScope.toDto() = ScopeDto(value, description)

data class AccessTokenDto(
    val id: Long,
    val name: String,
    val kind: AccessTokenKind,
    val tokenHint: String,
    val scopes: List<String>,
    /** null means every project. */
    val projectIds: List<Long>?,
    val createdAt: Instant,
    /** Personal tokens: when the token stops working; OAuth grants: when the grant ends unless it is used. */
    val expiresAt: Instant?,
    val lastUsedAt: Instant?,
)

fun AccessToken.toDto() = AccessTokenDto(
    id!!, name, kind, tokenHint, AgentScope.parse(scopes).map { it.value }, projectIdSet()?.sorted(), createdAt,
    refreshExpiresAt ?: expiresAt, lastUsedAt,
)

data class PersonalTokenRequest(
    @field:NotBlank @field:Size(max = 150) val name: String?,
    @field:NotEmpty val scopes: List<String>?,
    /** null or absent: every project, including future ones. */
    val projectIds: List<Long>? = null,
    /** null: never expires. */
    @field:Min(1) @field:Max(3650) val expiresInDays: Int? = null,
)

/** A personal token as created: [token] is shown once. */
data class IssuedTokenDto(val token: String, val accessToken: AccessTokenDto)

/** A pending browser sign-in of an agent, as the consent page shows it. */
data class AuthorizationRequestDto(
    val id: String,
    val clientName: String,
    /** Where the browser goes back to: host of the redirect URI, e.g. `localhost`. */
    val redirectHost: String,
    /** The redirect goes to this computer (loopback), as for CLI agents. */
    val loopback: Boolean,
    val requestedScopes: List<String>,
    /** Scopes the signed-in user's role can grant. */
    val availableScopes: List<ScopeDto>,
)

data class ConsentRequest(
    @field:NotEmpty val scopes: List<String>?,
    /** null: every project. */
    val projectIds: List<Long>? = null,
)

/** Where the consent page sends the browser: back to the agent, with a code or an error. */
data class ConsentResultDto(val redirectUrl: String)
