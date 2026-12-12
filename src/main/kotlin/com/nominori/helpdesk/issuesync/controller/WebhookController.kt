package com.nominori.helpdesk.issuesync.controller

import com.nominori.helpdesk.issuesync.dto.WebhookOutcome
import com.nominori.helpdesk.issuesync.service.IssueSyncService
import com.nominori.helpdesk.issuesync.tracker.Headers
import com.nominori.helpdesk.security.filter.AttemptLimiter
import com.nominori.helpdesk.web.InternalApi
import io.swagger.v3.oas.annotations.Hidden
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

/**
 * Issue webhooks from GitHub/GitLab (ADR-0006), on the public port. No API key: each delivery is authenticated by
 * the connection's webhook secret (HMAC signature or secret token). Unknown connections, connections without status
 * sync and bad signatures all count as failures per client address, which is blocked for a while after too many.
 */
@Hidden
@RestController
class WebhookController(private val sync: IssueSyncService) {
    private val failures = AttemptLimiter(maxFailures = 20, windowMillis = 60_000)

    @PostMapping("${InternalApi.PUBLIC_PREFIX}/v1/hooks/{connectionId}")
    fun deliver(
        @PathVariable connectionId: Long,
        @RequestBody(required = false) body: ByteArray?,
        request: HttpServletRequest,
    ): ResponseEntity<Void> {
        val client = request.remoteAddr.orEmpty()
        if (failures.isBlocked(client)) return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build()
        val outcome = sync.handleWebhook(connectionId, Headers { request.getHeader(it) }, body ?: ByteArray(0))
        return when (outcome) {
            WebhookOutcome.UNKNOWN -> {
                failures.recordFailure(client)
                ResponseEntity.notFound().build()
            }
            WebhookOutcome.UNAUTHORIZED -> {
                failures.recordFailure(client)
                ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
            }
            WebhookOutcome.IGNORED -> ResponseEntity.noContent().build()
            WebhookOutcome.APPLIED -> ResponseEntity.accepted().build()
        }
    }
}
