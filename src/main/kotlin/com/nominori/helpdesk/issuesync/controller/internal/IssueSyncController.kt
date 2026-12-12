package com.nominori.helpdesk.issuesync.controller.internal

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.issuesync.dto.IssueLinkDto
import com.nominori.helpdesk.issuesync.dto.WebhookInfoDto
import com.nominori.helpdesk.issuesync.dto.WebhookRegisterRequest
import com.nominori.helpdesk.issuesync.service.IssueSyncService
import com.nominori.helpdesk.web.InternalApi
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** Two-way issue status sync (ADR-0006): linked issues of a report, and webhook setup of a connection. */
@RestController
@RequestMapping(InternalApi.PREFIX)
class IssueSyncController(private val sync: IssueSyncService) {

    @Operation(summary = "External issues linked to a report, with their last known state")
    @GetMapping("/reports/{id}/issue-links")
    fun links(@PathVariable id: Long): List<IssueLinkDto> = sync.links(id)

    @Operation(summary = "Status sync setup of a connection: whether it is on, and the webhook URL")
    @GetMapping("/connections/{id}/webhook")
    @PreAuthorize("hasRole('ADMIN')")
    fun webhook(@PathVariable id: Long): WebhookInfoDto = sync.webhookInfo(id)

    @Operation(
        summary = "Register the issue webhook on a repository or project",
        description = "Creates the webhook through the tracker's API (GitHub: token needs Webhooks write; GitLab: " +
            "Maintainer). Turns status sync on with a generated secret when none is set.",
    )
    @PostMapping("/connections/{id}/webhook")
    @PreAuthorize("hasRole('ADMIN')")
    fun register(@PathVariable id: Long, @Valid @RequestBody req: WebhookRegisterRequest): ActionResult =
        sync.registerWebhook(id, req.project!!)

    @Operation(summary = "Turn status sync off (clears the webhook secret)")
    @DeleteMapping("/connections/{id}/webhook")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun disable(@PathVariable id: Long) = sync.disable(id)
}
