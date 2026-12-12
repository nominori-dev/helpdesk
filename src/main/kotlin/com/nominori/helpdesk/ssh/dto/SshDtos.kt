package com.nominori.helpdesk.ssh.dto

import com.nominori.helpdesk.ssh.model.SshHost
import com.nominori.helpdesk.ssh.model.SshSessionLog
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.time.Instant

data class SshHostDto(
    val id: Long,
    val name: String,
    val host: String,
    val port: Int,
    val defaultUser: String,
    /** Null until an admin accepts the host key on the first connection. */
    val hostKeyFingerprint: String?,
)

fun SshHost.toDto() = SshHostDto(id!!, name, host, port, defaultUser, hostKeyFingerprint)

data class SshHostSaveRequest(
    @field:NotBlank @field:Size(max = 150) val name: String?,
    @field:NotBlank @field:Size(max = 255) @field:Pattern(regexp = "[A-Za-z0-9.:\\[\\]_-]+", message = "must be a host name or address")
    val host: String?,
    @field:NotNull @field:Min(1) @field:Max(65535) val port: Int? = 22,
    @field:NotBlank @field:Size(max = 100) @field:Pattern(regexp = "[A-Za-z0-9._-]+", message = "must be a user name")
    val defaultUser: String?,
)

data class SshTicketRequest(
    @field:NotNull val hostId: Long?,
    /** Remote user; the host's default when blank. */
    @field:Size(max = 100) @field:Pattern(regexp = "[A-Za-z0-9._-]*", message = "must be a user name")
    val user: String? = null,
    /** OpenSSH public key line of the browser-held key (`ecdsa-sha2-nistp256 AAAA…`). */
    @field:NotBlank @field:Size(max = 2000) val publicKey: String?,
    @field:Min(10) @field:Max(500) val cols: Int = 80,
    @field:Min(5) @field:Max(200) val rows: Int = 24,
)

/** One-time, short-lived ticket for opening the terminal WebSocket at `/internal/api/ssh/terminal/{ticket}`. */
data class SshTicketDto(val ticket: String)

data class SshSessionLogDto(
    val id: Long,
    val username: String,
    val hostName: String,
    val remoteUser: String,
    val clientIp: String?,
    val startedAt: Instant,
    val endedAt: Instant?,
    val outcome: String?,
)

fun SshSessionLog.toDto() = SshSessionLogDto(id!!, username, hostName, remoteUser, clientIp, startedAt, endedAt, outcome)
