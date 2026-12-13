package com.nominori.helpdesk.ssh.terminal

import com.nominori.helpdesk.ssh.WhenSshEnabled
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component
import java.security.PublicKey
import java.security.SecureRandom
import java.time.Duration
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap

@ConfigurationProperties("helpdesk.ssh")
data class SshProperties(
    /** Web SSH is deprecated (ADR-0009): off unless explicitly enabled, see [com.nominori.helpdesk.ssh.WhenSshEnabled]. */
    val enabled: Boolean = false,
    /** Terminals without input or output for this long are closed. */
    val idleTimeout: Duration = Duration.ofMinutes(15),
    val maxSessionsPerUser: Int = 3,
    val maxSessions: Int = 20,
    val connectTimeout: Duration = Duration.ofSeconds(10),
    /** How long the browser has to answer a sign request or accept a host key. */
    val browserTimeout: Duration = Duration.ofSeconds(60),
)

class TooManyTerminalsException : RuntimeException("Too many open terminals")

/** What a ticket opens: checked and resolved when it is issued, used once by the WebSocket handshake. */
data class SshTicket(
    val username: String,
    val hostId: Long,
    val remoteUser: String,
    val publicKey: PublicKey,
    val cols: Int,
    val rows: Int,
    val expiresAt: Long,
)

/** One-time tickets, valid for 30 seconds, bound to the user who asked for them. In memory only. */
@Component
@WhenSshEnabled
class SshTickets {
    private val random = SecureRandom()
    private val tickets = ConcurrentHashMap<String, SshTicket>()

    fun issue(t: SshTicket): String {
        tickets.values.removeIf { it.expiresAt < System.currentTimeMillis() }
        val id = HexFormat.of().formatHex(ByteArray(24).also(random::nextBytes))
        tickets[id] = t
        return id
    }

    fun redeem(id: String, username: String): SshTicket? =
        tickets.remove(id)?.takeIf { it.username == username && it.expiresAt >= System.currentTimeMillis() }

    companion object {
        const val TTL_MS = 30_000L
    }
}
