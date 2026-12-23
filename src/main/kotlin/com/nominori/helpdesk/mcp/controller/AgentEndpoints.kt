package com.nominori.helpdesk.mcp.controller

import com.nominori.helpdesk.mcp.dto.AgentScope
import com.nominori.helpdesk.mcp.protocol.McpServer
import com.nominori.helpdesk.mcp.service.AccessTokenService
import com.nominori.helpdesk.mcp.service.AuthorizeOutcome
import com.nominori.helpdesk.mcp.service.ClientRegistration
import com.nominori.helpdesk.mcp.service.OAuthException
import com.nominori.helpdesk.mcp.service.OAuthService
import com.nominori.helpdesk.mcp.service.OAuthTokens
import com.nominori.helpdesk.security.filter.AttemptLimiter
import io.swagger.v3.oas.annotations.Hidden
import jakarta.servlet.http.HttpServletRequest
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Component
import org.springframework.util.MultiValueMap
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI

/**
 * Paths of the agent endpoints (ADR-0011). They are served where the admin frontend is (the internal port, behind
 * the frontend's proxy), never on the public API port.
 */
object AgentPaths {
    const val MCP = "/mcp"
    const val OAUTH = "/oauth"
    const val PROTECTED_RESOURCE = "/.well-known/oauth-protected-resource"
    const val AUTHORIZATION_SERVER = "/.well-known/oauth-authorization-server"

    /** The browser page that asks the signed-in user to approve an agent (frontend route). */
    const val CONSENT_PAGE = "/authorize"

}

/** The externally visible origin of the agent endpoints: `helpdesk.mcp.base-url`, or the request's own origin. */
@Component
class AgentUrls(@Value("\${helpdesk.mcp.base-url:}") private val configured: String) {
    fun base(req: HttpServletRequest): String =
        configured.trim().trimEnd('/').ifEmpty { ServletUriComponentsBuilder.fromContextPath(req).build().toUriString().trimEnd('/') }

    fun resource(req: HttpServletRequest) = base(req) + AgentPaths.MCP
    fun resourceMetadata(req: HttpServletRequest) = base(req) + AgentPaths.PROTECTED_RESOURCE + AgentPaths.MCP
}

/** OAuth 2.1 authorization server and protected resource metadata for MCP clients (ADR-0011). */
@Hidden
@RestController
class OAuthController(
    private val oauth: OAuthService,
    private val tokens: AccessTokenService,
    private val urls: AgentUrls,
    private val json: JsonMapper,
) {
    private val registrations = AttemptLimiter(maxFailures = 30, windowMillis = 3_600_000)
    private val authorizations = AttemptLimiter(maxFailures = 60, windowMillis = 600_000)
    private val tokenFailures = AttemptLimiter(maxFailures = 30, windowMillis = 60_000)

    /** RFC 9728, both at the root and with the resource path appended. */
    @GetMapping(AgentPaths.PROTECTED_RESOURCE, "${AgentPaths.PROTECTED_RESOURCE}${AgentPaths.MCP}")
    fun protectedResource(req: HttpServletRequest): ResponseEntity<Any> = metadata(
        mapOf(
            "resource" to urls.resource(req),
            "authorization_servers" to listOf(urls.base(req)),
            "scopes_supported" to AgentScope.entries.map { it.value },
            "bearer_methods_supported" to listOf("header"),
            "resource_name" to "Helpdesk",
        ),
    )

    /** RFC 8414. */
    @GetMapping(AgentPaths.AUTHORIZATION_SERVER, "${AgentPaths.AUTHORIZATION_SERVER}${AgentPaths.MCP}")
    fun authorizationServer(req: HttpServletRequest): ResponseEntity<Any> {
        val base = urls.base(req)
        return metadata(
            mapOf(
                "issuer" to base,
                "authorization_endpoint" to "$base${AgentPaths.OAUTH}/authorize",
                "token_endpoint" to "$base${AgentPaths.OAUTH}/token",
                "registration_endpoint" to "$base${AgentPaths.OAUTH}/register",
                "revocation_endpoint" to "$base${AgentPaths.OAUTH}/revoke",
                "response_types_supported" to listOf("code"),
                "grant_types_supported" to listOf("authorization_code", "refresh_token"),
                "code_challenge_methods_supported" to listOf("S256"),
                "token_endpoint_auth_methods_supported" to listOf("none"),
                "revocation_endpoint_auth_methods_supported" to listOf("none"),
                "scopes_supported" to AgentScope.entries.map { it.value },
            ),
        )
    }

    /** RFC 7591 dynamic client registration; public clients only. */
    @PostMapping("${AgentPaths.OAUTH}/register", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun register(@RequestBody body: JsonNode, req: HttpServletRequest): ResponseEntity<Any> {
        val ip = req.remoteAddr
        if (registrations.isBlocked(ip)) throw OAuthException("temporarily_unavailable", "Too many registrations", 429)
        registrations.recordFailure(ip) // counts registrations, not failures
        fun list(name: String): List<String>? =
            body.path(name).takeIf { it.isArray }?.let { n -> (0 until n.size()).map { n.get(it).asString("") } }
        val client = oauth.register(
            ClientRegistration(list("redirect_uris").orEmpty(), body.path("client_name").asString(null), list("grant_types"), list("response_types")),
        )
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(
            mapOf(
                "client_id" to client.clientId,
                "client_id_issued_at" to client.issuedAt,
                "client_name" to client.clientName,
                "redirect_uris" to client.redirectUris,
                "grant_types" to listOf("authorization_code", "refresh_token"),
                "response_types" to listOf("code"),
                "token_endpoint_auth_method" to "none",
            ),
        )
    }

    /** Validates the request and sends the browser to the consent page of the web UI (which signs in first). */
    @GetMapping("${AgentPaths.OAUTH}/authorize")
    fun authorize(@RequestParam params: Map<String, String>, req: HttpServletRequest): ResponseEntity<String> {
        val ip = req.remoteAddr
        if (authorizations.isBlocked(ip)) throw OAuthException("temporarily_unavailable", "Too many sign-in requests", 429)
        authorizations.recordFailure(ip) // counts requests, not failures
        return when (val outcome = oauth.authorize(params)) {
            is AuthorizeOutcome.Consent -> redirect("${AgentPaths.CONSENT_PAGE}?request=${outcome.requestId}")
            is AuthorizeOutcome.ErrorRedirect -> redirect(outcome.url)
            is AuthorizeOutcome.BadRequest -> ResponseEntity.badRequest().contentType(MediaType.TEXT_PLAIN)
                .body("Cannot sign in this agent: ${outcome.message}")
        }
    }

    @PostMapping("${AgentPaths.OAUTH}/token", consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE])
    fun token(@RequestParam form: MultiValueMap<String, String>, req: HttpServletRequest): ResponseEntity<Any> {
        val ip = req.remoteAddr
        if (tokenFailures.isBlocked(ip)) throw OAuthException("temporarily_unavailable", "Too many failed attempts", 429)
        val p = form.toSingleValueMap()
        try {
            val issued: OAuthTokens = when (p["grant_type"]) {
                "authorization_code" -> oauth.exchangeCode(p["client_id"], p["code"], p["redirect_uri"], p["code_verifier"])
                "refresh_token" -> oauth.refresh(p["client_id"], p["refresh_token"])
                else -> throw OAuthException("unsupported_grant_type", "Supported: authorization_code, refresh_token")
            }
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.PRAGMA, "no-cache").body(
                mapOf(
                    "access_token" to issued.accessToken,
                    "token_type" to "Bearer",
                    "expires_in" to issued.expiresIn,
                    "refresh_token" to issued.refreshToken,
                    "scope" to issued.scope,
                ),
            )
        } catch (e: OAuthException) {
            tokenFailures.recordFailure(ip)
            throw e
        }
    }

    /** RFC 7009. */
    @PostMapping("${AgentPaths.OAUTH}/revoke", consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE])
    fun revoke(@RequestParam form: MultiValueMap<String, String>): ResponseEntity<Void> {
        form.getFirst("token")?.let(tokens::revokeRaw)
        return ResponseEntity.ok().build()
    }

    @ExceptionHandler(OAuthException::class)
    fun oauthError(e: OAuthException): ResponseEntity<Any> =
        ResponseEntity.status(e.status).cacheControl(CacheControl.noStore())
            .body(mapOf("error" to e.code, "error_description" to e.message))

    private fun metadata(body: Map<String, Any>): ResponseEntity<Any> =
        ResponseEntity.ok().header(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*").body(body)

    private fun redirect(location: String): ResponseEntity<String> =
        ResponseEntity.status(HttpStatus.FOUND).location(URI.create(location)).cacheControl(CacheControl.noStore()).build()
}

/**
 * The MCP endpoint (Streamable HTTP, ADR-0011). Authenticated with a bearer token: a personal token or one from the
 * browser sign-in. Without a valid token it answers 401 with the protected resource metadata, which starts the
 * sign-in in clients that support it.
 */
@Hidden
@RestController
class McpController(
    private val server: McpServer,
    private val tokens: AccessTokenService,
    private val urls: AgentUrls,
    private val json: JsonMapper,
) {
    private val failures = AttemptLimiter(maxFailures = 30, windowMillis = 60_000)

    @PostMapping(AgentPaths.MCP)
    fun post(@RequestBody(required = false) body: ByteArray?, req: HttpServletRequest): ResponseEntity<Any> {
        val ip = req.remoteAddr
        if (failures.isBlocked(ip)) return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "60").build()
        val origin = req.getHeader(HttpHeaders.ORIGIN)
        // DNS rebinding protection: browsers may only call us from our own origin
        if (origin != null && origin.trimEnd('/') != urls.base(req)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build()
        val header = req.getHeader(HttpHeaders.AUTHORIZATION).orEmpty()
        val raw = header.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.substring(7)?.trim()
        val principal = raw?.takeIf { it.isNotEmpty() }?.let(tokens::authenticate)
        if (principal == null) {
            if (raw != null) failures.recordFailure(ip)
            val error = if (raw != null) """, error="invalid_token"""" else ""
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(
                HttpHeaders.WWW_AUTHENTICATE,
                """Bearer resource_metadata="${urls.resourceMetadata(req)}", scope="${AgentScope.format(AgentScope.entries)}"$error""",
            ).build()
        }
        val version = req.getHeader("MCP-Protocol-Version")
        if (version != null && version !in McpServer.SUPPORTED_VERSIONS) {
            return ResponseEntity.badRequest().body(server.error(null, McpServer.INVALID_REQUEST, "Unsupported MCP-Protocol-Version $version"))
        }
        val message = try {
            json.readTree(body ?: ByteArray(0))
        } catch (e: Exception) {
            return ResponseEntity.badRequest().body(server.error(null, McpServer.PARSE_ERROR, "Parse error"))
        }
        val response = server.handle(principal, message, version) ?: return ResponseEntity.accepted().build()
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(response)
    }

    /** No server-initiated stream and no sessions (stateless server). */
    @GetMapping(AgentPaths.MCP)
    fun get(): ResponseEntity<Void> = ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).header(HttpHeaders.ALLOW, "POST").build()

    @DeleteMapping(AgentPaths.MCP)
    fun delete(): ResponseEntity<Void> = ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).header(HttpHeaders.ALLOW, "POST").build()
}
