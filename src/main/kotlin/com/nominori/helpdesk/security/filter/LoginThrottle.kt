package com.nominori.helpdesk.security.filter

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.event.EventListener
import org.springframework.http.HttpMethod
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent
import org.springframework.security.authentication.event.AuthenticationSuccessEvent
import org.springframework.security.web.authentication.WebAuthenticationDetails
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Brute-force damping for the form login: 5 bad passwords per (client, username) and 30 per client within
 * 15 minutes answer 429 before the password is even checked. Behind a reverse proxy make sure the container
 * resolves the real client address (server.forward-headers-strategy), otherwise all users share one bucket.
 */
@Component
class LoginThrottle {
    private val perUser = AttemptLimiter(maxFailures = 5, windowMillis = WINDOW)
    private val perClient = AttemptLimiter(maxFailures = 30, windowMillis = WINDOW)

    fun isBlocked(ip: String, username: String) = perUser.isBlocked(userKey(ip, username)) || perClient.isBlocked(ip)

    @EventListener
    fun onFailure(e: AuthenticationFailureBadCredentialsEvent) {
        val ip = (e.authentication.details as? WebAuthenticationDetails)?.remoteAddress ?: return
        perUser.recordFailure(userKey(ip, e.authentication.name.orEmpty()))
        perClient.recordFailure(ip)
    }

    @EventListener
    fun onSuccess(e: AuthenticationSuccessEvent) {
        val ip = (e.authentication.details as? WebAuthenticationDetails)?.remoteAddress ?: return
        perUser.reset(userKey(ip, e.authentication.name.orEmpty()))
    }

    private fun userKey(ip: String, username: String) = "$ip|${username.trim().lowercase()}"

    private companion object {
        const val WINDOW = 15 * 60_000L
    }
}

class LoginThrottleFilter(private val throttle: LoginThrottle) : OncePerRequestFilter() {
    override fun shouldNotFilter(req: HttpServletRequest) =
        !(req.method == HttpMethod.POST.name() && req.requestURI.removePrefix(req.contextPath) == "/login")

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        if (throttle.isBlocked(req.remoteAddr, req.getParameter("username").orEmpty())) {
            res.status = 429
            res.setHeader("Retry-After", "900")
            res.contentType = "text/html;charset=UTF-8"
            res.writer.write(
                "<!doctype html><meta charset=utf-8><title>Too many attempts</title>" +
                    "<body style=\"font-family:system-ui;max-width:32em;margin:15vh auto;padding:0 1em\">" +
                    "<h2>Too many failed login attempts</h2><p>Try again in 15 minutes.</p><p><a href=\"login\">Back to login</a></p>"
            )
            return
        }
        chain.doFilter(req, res)
    }
}
