package com.nominori.helpdesk.security.controller.internal

import io.swagger.v3.oas.annotations.Parameter
import com.nominori.helpdesk.security.config.InternalCsrf
import com.nominori.helpdesk.security.filter.LoginThrottle
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApi
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration
import org.springframework.security.core.AuthenticationException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.authentication.WebAuthenticationDetails
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class LoginRequest(@field:NotBlank val username: String, @field:NotBlank val password: String)

data class CsrfTokenDto(val headerName: String, val token: String)

/** Session login for the admin frontend. Logout is `POST /internal/api/auth/logout`, handled by the filter chain. */
@RestController
@RequestMapping("${InternalApi.PREFIX}/auth")
class AuthController(
    private val authConfig: AuthenticationConfiguration,
    private val users: UserService,
    private val throttle: LoginThrottle,
    csrf: InternalCsrf,
) {
    private val contextRepository = HttpSessionSecurityContextRepository()
    private val sessionStrategy = CompositeSessionAuthenticationStrategy(
        listOf(ChangeSessionIdAuthenticationStrategy(), CsrfAuthenticationStrategy(csrf.repository)),
    )

    /** Returns the CSRF token (and sets the XSRF-TOKEN cookie); call once before the first state-changing request. */
    @GetMapping("/csrf")
    fun csrf(@Parameter(hidden = true) token: CsrfToken) = CsrfTokenDto(token.headerName, token.token)

    @PostMapping("/login")
    fun login(@Valid @RequestBody req: LoginRequest, request: HttpServletRequest, response: HttpServletResponse): ResponseEntity<Any> {
        if (throttle.isBlocked(request.remoteAddr, req.username)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "900")
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Too many failed login attempts"))
        }
        val token = UsernamePasswordAuthenticationToken.unauthenticated(req.username, req.password)
            .apply { details = WebAuthenticationDetails(request) }
        val auth = try {
            authConfig.authenticationManager.authenticate(token)
        } catch (_: AuthenticationException) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid username or password"))
        }
        sessionStrategy.onAuthentication(auth, request, response)
        val context = SecurityContextHolder.createEmptyContext().apply { authentication = auth }
        SecurityContextHolder.setContext(context)
        contextRepository.saveContext(context, request, response)
        return ResponseEntity.ok(users.findByUsername(auth.name)!!)
    }
}
