package com.nominori.helpdesk.security.filter

import org.springframework.context.event.EventListener
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent
import org.springframework.security.authentication.event.AuthenticationSuccessEvent
import org.springframework.security.web.authentication.WebAuthenticationDetails
import org.springframework.stereotype.Component

/**
 * Brute-force damping for the operator login (`POST /internal/api/auth/login`, checked in AuthController): 5 bad passwords per (client, username) and 30 per client within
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
