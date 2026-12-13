package com.nominori.helpdesk.mcp.controller.internal

import com.nominori.helpdesk.mcp.dto.AccessTokenDto
import com.nominori.helpdesk.mcp.dto.AuthorizationRequestDto
import com.nominori.helpdesk.mcp.dto.ConsentRequest
import com.nominori.helpdesk.mcp.dto.ConsentResultDto
import com.nominori.helpdesk.mcp.dto.IssuedTokenDto
import com.nominori.helpdesk.mcp.dto.PersonalTokenRequest
import com.nominori.helpdesk.mcp.dto.ScopeDto
import com.nominori.helpdesk.mcp.dto.toDto
import com.nominori.helpdesk.mcp.service.AccessTokenService
import com.nominori.helpdesk.mcp.service.OAuthService
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApi
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** The signed-in user's agent access (ADR-0011): personal tokens, sign-ins of agents, and their consent page. */
@RestController
@RequestMapping("${InternalApi.PREFIX}/agent-access")
class AgentAccessController(
    private val tokens: AccessTokenService,
    private val oauth: OAuthService,
    private val users: UserService,
) {
    @Operation(summary = "Scopes the signed-in user can grant to agents")
    @GetMapping("/scopes")
    fun scopes(auth: Authentication): List<ScopeDto> =
        tokens.scopesFor(users.currentUser(auth.name).role).map { it.toDto() }

    @Operation(summary = "The signed-in user's personal tokens and agent sign-ins")
    @GetMapping("/tokens")
    fun list(auth: Authentication): List<AccessTokenDto> = tokens.list(auth.name)

    @Operation(summary = "Create a personal token", description = "The token is in the response once and never again.")
    @PostMapping("/tokens")
    @ResponseStatus(HttpStatus.CREATED)
    fun create(auth: Authentication, @Valid @RequestBody req: PersonalTokenRequest): IssuedTokenDto = tokens.createPersonal(auth.name, req)

    @Operation(summary = "Revoke a personal token or an agent sign-in")
    @DeleteMapping("/tokens/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun revoke(auth: Authentication, @PathVariable id: Long) = tokens.revoke(auth.name, id)

    @Operation(summary = "A pending agent sign-in, for the consent page")
    @GetMapping("/authorizations/{id}")
    fun authorization(auth: Authentication, @PathVariable id: String): AuthorizationRequestDto = oauth.describe(auth.name, id)

    @Operation(summary = "Approve an agent sign-in", description = "Answers the URL to send the browser to (back to the agent).")
    @PostMapping("/authorizations/{id}/approve")
    fun approve(auth: Authentication, @PathVariable id: String, @Valid @RequestBody req: ConsentRequest): ConsentResultDto =
        ConsentResultDto(oauth.approve(auth.name, id, req))

    @Operation(summary = "Deny an agent sign-in")
    @PostMapping("/authorizations/{id}/deny")
    fun deny(@PathVariable id: String): ConsentResultDto = ConsentResultDto(oauth.deny(id))
}
