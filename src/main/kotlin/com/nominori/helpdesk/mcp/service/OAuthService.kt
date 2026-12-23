package com.nominori.helpdesk.mcp.service

import com.nominori.helpdesk.mcp.dto.AgentScope
import com.nominori.helpdesk.mcp.dto.AuthorizationRequestDto
import com.nominori.helpdesk.mcp.dto.ConsentRequest
import com.nominori.helpdesk.mcp.dto.toDto
import com.nominori.helpdesk.mcp.model.OAuthClient
import com.nominori.helpdesk.mcp.repository.OAuthClientRepository
import com.nominori.helpdesk.security.event.PasswordChangedEvent
import com.nominori.helpdesk.security.service.UserService
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/** Dynamic client registration request (RFC 7591), the fields we use. */
data class ClientRegistration(
    val redirectUris: List<String>,
    val clientName: String?,
    val grantTypes: List<String>?,
    val responseTypes: List<String>?,
)

data class RegisteredClient(val clientId: String, val clientName: String, val redirectUris: List<String>, val issuedAt: Long)

/** What `GET /oauth/authorize` answers. */
sealed interface AuthorizeOutcome {
    /** Valid request: the browser goes to the consent page with this request id. */
    data class Consent(val requestId: String) : AuthorizeOutcome

    /** Invalid request with a trusted redirect URI: the error goes back to the client. */
    data class ErrorRedirect(val url: String) : AuthorizeOutcome

    /** The client or redirect URI cannot be trusted: shown to the user, never redirected (RFC 6749 §4.1.2.1). */
    data class BadRequest(val message: String) : AuthorizeOutcome
}

/**
 * The OAuth 2.1 authorization server for MCP clients (ADR-0011): dynamic registration of public clients,
 * authorization code flow with mandatory PKCE (S256), consent in the web UI, and refresh token rotation. Pending
 * requests and codes live in memory for a few minutes.
 */
@Service
class OAuthService(
    private val clients: OAuthClientRepository,
    private val tokens: AccessTokenService,
    private val users: UserService,
) {
    private val random = SecureRandom()

    private data class Pending(
        val id: String, val client: OAuthClient, val redirectUri: String, val state: String?, val challenge: String,
        val requested: Set<AgentScope>, val createdAt: Long = System.currentTimeMillis(),
    )

    private data class Code(
        val clientRowId: Long, val redirectUri: String, val challenge: String, val userId: Long,
        val scopes: Set<AgentScope>, val projectIds: String?, val createdAt: Long = System.currentTimeMillis(),
    )

    private val pending = ConcurrentHashMap<String, Pending>()
    private val codes = ConcurrentHashMap<String, Code>()

    @Transactional
    fun register(req: ClientRegistration): RegisteredClient {
        val uris = req.redirectUris.map { it.trim() }.distinct()
        if (uris.isEmpty() || uris.size > 10) throw OAuthException("invalid_redirect_uri", "Give 1 to 10 redirect_uris")
        uris.forEach { if (!allowedRedirect(it)) throw OAuthException("invalid_redirect_uri", "Redirect URI not allowed: $it") }
        req.grantTypes?.let { g ->
            if (!g.contains("authorization_code") || !SUPPORTED_GRANTS.containsAll(g)) {
                throw OAuthException("invalid_client_metadata", "Supported grant types: authorization_code, refresh_token")
            }
        }
        req.responseTypes?.let { if (it != listOf("code")) throw OAuthException("invalid_client_metadata", "Only the code response type is supported") }
        val name = req.clientName?.trim()?.take(200)?.ifEmpty { null } ?: "MCP client"
        val client = clients.save(OAuthClient(randomId(24), name, uris.joinToString("\n")))
        return RegisteredClient(client.clientId, client.clientName, uris, client.createdAt.epochSecond)
    }

    @Transactional(readOnly = true)
    fun authorize(params: Map<String, String>): AuthorizeOutcome {
        val client = params["client_id"]?.let(clients::findByClientId) ?: return AuthorizeOutcome.BadRequest("Unknown client_id")
        val registered = client.redirectUriList()
        val redirect = params["redirect_uri"]?.trim()?.ifEmpty { null } ?: registered.singleOrNull()
            ?: return AuthorizeOutcome.BadRequest("redirect_uri is required")
        if (registered.none { redirectMatches(it, redirect) }) return AuthorizeOutcome.BadRequest("redirect_uri is not registered for this client")
        val state = params["state"]
        if (state != null && state.length > MAX_STATE) return AuthorizeOutcome.BadRequest("state is too long")
        fun fail(code: String, description: String) = AuthorizeOutcome.ErrorRedirect(
            withParams(redirect, mapOf("error" to code, "error_description" to description, "state" to state)),
        )
        if (params["response_type"] != "code") return fail("unsupported_response_type", "Only response_type=code is supported")
        val challenge = params["code_challenge"]?.takeIf { it.matches(PKCE_CHALLENGE) }
            ?: return fail("invalid_request", "PKCE code_challenge is required")
        if (params["code_challenge_method"] != "S256") return fail("invalid_request", "code_challenge_method must be S256")
        val requested = AgentScope.parse(params["scope"]).ifEmpty { AgentScope.DEFAULT }
        prune()
        val p = Pending(randomId(32), client, redirect, state, challenge, requested)
        pending[p.id] = p
        return AuthorizeOutcome.Consent(p.id)
    }

    /** The pending request for the consent page of [username]. */
    fun describe(username: String, id: String): AuthorizationRequestDto {
        val p = pending(id)
        val user = users.findByUsername(username) ?: throw NoSuchElementException("User not found")
        val available = tokens.scopesFor(user.role)
        val host = URI.create(p.redirectUri).let { it.host ?: it.scheme }
        return AuthorizationRequestDto(
            p.id, p.client.clientName, host, isLoopback(p.redirectUri),
            p.requested.filter { it in available }.map { it.value }, available.map { it.toDto() },
        )
    }

    /** Approves a pending request as [username]: returns the client's redirect URL with a one-time code. */
    fun approve(username: String, id: String, consent: ConsentRequest): String {
        val p = pending(id)
        val user = users.findByUsername(username)?.takeIf { it.enabled } ?: throw NoSuchElementException("User not found")
        val scopes = tokens.grantable(user, consent.scopes.orEmpty())
        val projects = tokens.projectList(consent.projectIds)
        pending.remove(id)
        val code = randomId(32)
        codes[code] = Code(p.client.id!!, p.redirectUri, p.challenge, user.id, scopes, projects)
        return withParams(p.redirectUri, mapOf("code" to code, "state" to p.state))
    }

    fun deny(id: String): String {
        val p = pending.remove(id) ?: throw NoSuchElementException("Sign-in request not found or expired")
        return withParams(p.redirectUri, mapOf("error" to "access_denied", "error_description" to "The user denied access", "state" to p.state))
    }

    /** Token endpoint, `authorization_code` grant. */
    @Transactional
    fun exchangeCode(clientId: String?, code: String?, redirectUri: String?, verifier: String?): OAuthTokens {
        val client = client(clientId)
        val c = code?.let { codes.remove(it) } ?: throw OAuthException("invalid_grant", "Unknown, used or expired code")
        if (System.currentTimeMillis() - c.createdAt > CODE_TTL_MS) throw OAuthException("invalid_grant", "Code expired")
        if (c.clientRowId != client.id) throw OAuthException("invalid_grant", "Code was issued to another client")
        if (redirectUri != null && redirectUri != c.redirectUri) throw OAuthException("invalid_grant", "redirect_uri does not match")
        if (verifier == null || !verifier.matches(PKCE_VERIFIER) || s256(verifier) != c.challenge) {
            throw OAuthException("invalid_grant", "PKCE verification failed")
        }
        return tokens.issueGrant(c.userId, client, c.scopes, c.projectIds)
    }

    /** Token endpoint, `refresh_token` grant. */
    @Transactional(noRollbackFor = [OAuthException::class])
    fun refresh(clientId: String?, refreshToken: String?): OAuthTokens =
        tokens.refresh(client(clientId), refreshToken ?: throw OAuthException("invalid_request", "refresh_token is required"))

    private fun client(clientId: String?) =
        clientId?.let(clients::findByClientId) ?: throw OAuthException("invalid_client", "Unknown client_id", 401)

    private fun pending(id: String): Pending {
        val p = pending[id] ?: throw NoSuchElementException("Sign-in request not found or expired")
        if (System.currentTimeMillis() - p.createdAt > PENDING_TTL_MS) {
            pending.remove(id)
            throw NoSuchElementException("Sign-in request not found or expired")
        }
        return p
    }

    private fun prune() {
        val now = System.currentTimeMillis()
        pending.entries.removeIf { now - it.value.createdAt > PENDING_TTL_MS }
        codes.entries.removeIf { now - it.value.createdAt > CODE_TTL_MS }
        // Make room instead of refusing: a flood of requests must not lock everybody out.
        val excess = pending.size - MAX_PENDING + 1
        if (excess > 0) pending.values.sortedBy { it.createdAt }.take(excess).forEach { pending.remove(it.id) }
    }

    /** Codes approved before the password changed must not become new tokens after it. */
    @EventListener
    fun onPasswordChanged(e: PasswordChangedEvent) {
        codes.values.removeIf { it.userId == e.userId }
    }

    private fun randomId(bytes: Int) = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also(random::nextBytes))

    companion object {
        const val PENDING_TTL_MS = 10 * 60_000L
        const val CODE_TTL_MS = 60_000L
        const val MAX_PENDING = 1_000
        const val MAX_STATE = 4_000
        val SUPPORTED_GRANTS = setOf("authorization_code", "refresh_token")
        private val PKCE_CHALLENGE = Regex("^[A-Za-z0-9_-]{43}$")
        private val PKCE_VERIFIER = Regex("^[A-Za-z0-9._~-]{43,128}$")
        private val LOOPBACK = setOf("localhost", "127.0.0.1", "[::1]", "::1")
        private val FORBIDDEN_SCHEMES = setOf("javascript", "data", "file", "vbscript", "about", "blob")

        fun s256(verifier: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

        fun isLoopback(uri: String) = runCatching { URI.create(uri) }.getOrNull()?.let { it.scheme == "http" && it.host in LOOPBACK } == true

        /**
         * Redirect URIs we accept (RFC 8252): http on a loopback address, https, or a private-use scheme of a native
         * app (e.g. `cursor://...`). No fragments.
         */
        fun allowedRedirect(uri: String): Boolean {
            if (uri.length > 2000) return false
            val u = runCatching { URI.create(uri) }.getOrNull() ?: return false
            if (u.fragment != null || u.scheme == null) return false
            return when (val scheme = u.scheme.lowercase()) {
                "http" -> u.host in LOOPBACK
                "https" -> !u.host.isNullOrBlank()
                else -> scheme !in FORBIDDEN_SCHEMES && scheme.matches(Regex("^[a-z][a-z0-9+.-]*$"))
            }
        }

        /** Exact match, except that loopback redirects may use any port (RFC 8252 §7.3). */
        fun redirectMatches(registered: String, requested: String): Boolean {
            if (registered == requested) return true
            val a = runCatching { URI.create(registered) }.getOrNull() ?: return false
            val b = runCatching { URI.create(requested) }.getOrNull() ?: return false
            return a.scheme == "http" && b.scheme == "http" && a.host in LOOPBACK && a.host == b.host && b.rawFragment == null &&
                a.rawPath.orEmpty() == b.rawPath.orEmpty() && a.rawQuery == b.rawQuery
        }

        /** Appends [params] strictly encoded; [uri] itself stays exactly as registered. */
        fun withParams(uri: String, params: Map<String, String?>): String {
            val query = params.entries.filter { it.value != null }.joinToString("&") { (k, v) -> "$k=${encode(v!!)}" }
            val separator = when {
                '?' !in uri -> "?"
                uri.endsWith('?') || uri.endsWith('&') -> ""
                else -> "&"
            }
            return uri + separator + query
        }

        private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")
    }
}
