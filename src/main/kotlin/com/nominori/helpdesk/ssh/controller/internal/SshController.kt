package com.nominori.helpdesk.ssh.controller.internal

import com.nominori.helpdesk.ssh.WhenSshEnabled
import com.nominori.helpdesk.ssh.dto.SshHostDto
import com.nominori.helpdesk.ssh.dto.SshHostSaveRequest
import com.nominori.helpdesk.ssh.dto.SshSessionLogDto
import com.nominori.helpdesk.ssh.dto.SshTicketDto
import com.nominori.helpdesk.ssh.dto.SshTicketRequest
import com.nominori.helpdesk.ssh.service.SshHostService
import com.nominori.helpdesk.ssh.terminal.SshKeys
import com.nominori.helpdesk.ssh.terminal.SshProperties
import com.nominori.helpdesk.ssh.terminal.SshTerminalHandler
import com.nominori.helpdesk.ssh.terminal.SshTicket
import com.nominori.helpdesk.ssh.terminal.SshTickets
import com.nominori.helpdesk.ssh.terminal.TooManyTerminalsException
import com.nominori.helpdesk.web.InternalApi
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * SSH hosts and terminal tickets (ADR-0009). Admins only: a terminal is server access.
 *
 * Deprecated and disabled by default (see [WhenSshEnabled]); the API document marks these operations deprecated.
 */
@Deprecated("Web SSH is disabled pending a security review (ADR-0009)")
@RestController
@WhenSshEnabled
@RequestMapping("${InternalApi.PREFIX}/ssh")
@PreAuthorize("hasRole('ADMIN')")
class SshController(
    private val hosts: SshHostService,
    private val tickets: SshTickets,
    private val terminals: SshTerminalHandler,
    private val props: SshProperties,
) {
    @GetMapping("/hosts")
    fun list(): List<SshHostDto> = hosts.list()

    @PostMapping("/hosts")
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody req: SshHostSaveRequest): SshHostDto = hosts.create(req)

    @Operation(summary = "Update a host", description = "A new address or port forgets the trusted host key.")
    @PutMapping("/hosts/{id}")
    fun update(@PathVariable id: Long, @Valid @RequestBody req: SshHostSaveRequest): SshHostDto = hosts.update(id, req)

    @DeleteMapping("/hosts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: Long) = hosts.delete(id)

    @Operation(summary = "Forget the trusted host key", description = "The next connection shows the host key for acceptance again.")
    @DeleteMapping("/hosts/{id}/host-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun forgetHostKey(@PathVariable id: Long) = hosts.forgetHostKey(id)

    @Operation(
        summary = "Get a terminal ticket",
        description = "Open the WebSocket `/internal/api/ssh/terminal/{ticket}` within 30 seconds. The browser signs " +
            "the authentication with the private key matching `publicKey`; the key itself never reaches the server.",
    )
    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    fun ticket(@Valid @RequestBody req: SshTicketRequest, auth: Authentication): SshTicketDto {
        if (terminals.open() >= props.maxSessions || terminals.openFor(auth.name) >= props.maxSessionsPerUser) {
            throw TooManyTerminalsException()
        }
        val host = hosts.get(req.hostId!!)
        val key = SshKeys.parsePublicKey(req.publicKey!!)
        val user = req.user?.trim()?.takeIf { it.isNotEmpty() } ?: host.defaultUser
        return SshTicketDto(tickets.issue(SshTicket(auth.name, host.id, user, key, req.cols, req.rows,
            System.currentTimeMillis() + SshTickets.TTL_MS)))
    }

    @Operation(summary = "Recent terminal sessions", description = "Who connected where and when; never what was typed.")
    @GetMapping("/sessions")
    fun sessions(@RequestParam(defaultValue = "100") limit: Int): List<SshSessionLogDto> = hosts.sessions(limit)

    @ExceptionHandler(TooManyTerminalsException::class)
    fun tooMany(e: TooManyTerminalsException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.message!!)
}
