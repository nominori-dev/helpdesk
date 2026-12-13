package com.nominori.helpdesk.ssh.terminal

import com.nominori.helpdesk.ssh.WhenSshEnabled
import com.nominori.helpdesk.ssh.dto.SshHostDto
import com.nominori.helpdesk.ssh.service.SshHostService
import org.apache.sshd.client.SshClient
import org.apache.sshd.client.channel.ChannelShell
import org.apache.sshd.client.channel.ClientChannelEvent
import org.apache.sshd.client.session.ClientSession
import org.apache.sshd.common.AttributeRepository
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.web.socket.BinaryMessage
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.AbstractWebSocketHandler
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator
import tools.jackson.databind.json.JsonMapper
import java.io.OutputStream
import java.util.Base64
import java.util.EnumSet
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Web terminal over a WebSocket (ADR-0009). Binary frames carry terminal input and output. JSON text frames carry
 * control messages:
 * - browser → server: `resize {cols, rows}`, `sign-result {id, signature}`, `sign-error {id}`, `hostkey {accept}`.
 * - server → browser: `status {state}`, `sign {id, algo, data}`, `hostkey {fingerprint, keyType}`, `closed {reason}`.
 *
 * Nothing typed or shown is logged or stored; the session log keeps who, where and when.
 */
@Component
@WhenSshEnabled
class SshTerminalHandler(
    private val client: SshClient,
    private val hosts: SshHostService,
    private val props: SshProperties,
    private val json: JsonMapper,
) : AbstractWebSocketHandler() {
    private val log = LoggerFactory.getLogger(javaClass)
    private val terminals = ConcurrentHashMap<String, Terminal>()

    fun openFor(username: String) = terminals.values.count { it.ticket.username == username }
    fun open() = terminals.size

    override fun afterConnectionEstablished(session: WebSocketSession) {
        val ticket = session.attributes[SshHandshakeInterceptor.TICKET] as SshTicket
        session.textMessageSizeLimit = 64 * 1024
        session.binaryMessageSizeLimit = 64 * 1024
        val ws = ConcurrentWebSocketSessionDecorator(session, 10_000, 1 shl 20)
        if (open() >= props.maxSessions || openFor(ticket.username) >= props.maxSessionsPerUser) {
            ws.close(CloseStatus.POLICY_VIOLATION.withReason("Too many open terminals"))
            return
        }
        val terminal = Terminal(ws, ticket, session.attributes[SshHandshakeInterceptor.CLIENT_IP] as String?)
        terminals[session.id] = terminal
        Thread.ofVirtual().name("ssh-${session.id}").start(terminal::run)
    }

    override fun handleBinaryMessage(session: WebSocketSession, message: BinaryMessage) {
        terminals[session.id]?.input(message.payload)
    }

    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
        val t = terminals[session.id] ?: return
        val msg = runCatching { json.readTree(message.payload) }.getOrNull() ?: return
        when (msg.path("type").asString("")) {
            "resize" -> t.resize(msg.path("cols").asInt(0), msg.path("rows").asInt(0))
            "sign-result" -> t.signAnswer(msg.path("id").asInt(-1), msg.path("signature").asString(""))
            "sign-error" -> t.signAnswer(msg.path("id").asInt(-1), null)
            "hostkey" -> t.hostKeyAnswer(msg.path("accept").asBoolean(false))
        }
    }

    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
        terminals.remove(session.id)?.close("Browser disconnected")
    }

    override fun supportsPartialMessages() = false

    @Scheduled(fixedDelay = 30_000)
    fun closeIdle() {
        val limit = System.currentTimeMillis() - props.idleTimeout.toMillis()
        terminals.values.filter { it.lastActivity < limit }.forEach { it.close("Idle timeout") }
    }

    private inner class Terminal(val ws: WebSocketSession, val ticket: SshTicket, val clientIp: String?) {
        @Volatile var lastActivity = System.currentTimeMillis()
        @Volatile private var ssh: ClientSession? = null
        @Volatile private var channel: ChannelShell? = null
        @Volatile private var closed = false
        private val signIds = AtomicInteger()
        private val signs = ConcurrentHashMap<Int, CompletableFuture<ByteArray?>>()
        @Volatile private var hostKeyDecision: CompletableFuture<Boolean>? = null
        private var logId: Long? = null

        fun run() {
            val outcome = runCatching { connectAndPump() }.fold({ it }, { e ->
                log.debug("SSH terminal failed", e)
                e.message ?: e.javaClass.simpleName
            })
            close(outcome)
        }

        private fun connectAndPump(): String {
            val host = hosts.get(ticket.hostId)
            logId = hosts.logStart(ticket.username, host, ticket.remoteUser, clientIp)
            status("connecting")
            val session = connect(host, trustNew = true)
            ssh = session
            val shell = session.createShellChannel().apply {
                ptyType = "xterm-256color"
                ptyColumns = ticket.cols
                ptyLines = ticket.rows
                isAgentForwarding = false
                isRedirectErrorStream = true
                out = TerminalOutput()
            }
            channel = shell
            shell.open().verify(props.connectTimeout.toMillis())
            status("open")
            shell.waitFor(EnumSet.of(ClientChannelEvent.CLOSED), 0L)
            return "Connection closed"
        }

        /** Connects and authenticates; an untrusted host key is shown to the admin and the connection retried once. */
        private fun connect(host: SshHostDto, trustNew: Boolean): ClientSession {
            val check = HostKeyCheck(host.hostKeyFingerprint)
            val context = AttributeRepository.ofAttributesMap(mapOf(
                TrustOnFirstUse.CHECK to check,
                BrowserAgentFactory.IDENTITY to BrowserIdentity(ticket.publicKey, ::sign),
            ))
            val session = client.connect(ticket.remoteUser, host.host, host.port, context)
                .verify(props.connectTimeout.toMillis()).session
            try {
                status("authenticating")
                session.auth().verify(props.browserTimeout.toMillis() + props.connectTimeout.toMillis())
                return session
            } catch (e: Exception) {
                session.close(true)
                if (check.mismatch) {
                    throw IllegalStateException("Host key changed: trusted ${check.expected}, server sent ${check.seen}")
                }
                if (check.unknown && trustNew && !closed) {
                    val decision = CompletableFuture<Boolean>().also { hostKeyDecision = it }
                    send(mapOf("type" to "hostkey", "fingerprint" to check.seen, "keyType" to check.seenType))
                    val accepted = runCatching { decision.get(props.browserTimeout.toSeconds(), TimeUnit.SECONDS) }.getOrDefault(false)
                    if (!accepted) throw IllegalStateException("Host key not accepted")
                    hosts.trustHostKey(host.id, check.seen!!)
                    status("connecting")
                    return connect(host.copy(hostKeyFingerprint = check.seen), trustNew = false)
                }
                throw IllegalStateException(e.message ?: "Authentication failed", e)
            }
        }

        /** Called by MINA's authentication: the browser signs, the private key stays there. */
        private fun sign(algo: String, data: ByteArray): ByteArray {
            check(signIds.get() < MAX_SIGNS) { "Too many sign requests" }
            val id = signIds.incrementAndGet()
            val answer = CompletableFuture<ByteArray?>().also { signs[id] = it }
            send(mapOf("type" to "sign", "id" to id, "algo" to algo, "data" to Base64.getEncoder().encodeToString(data)))
            try {
                return answer.get(props.browserTimeout.toSeconds(), TimeUnit.SECONDS) ?: error("The browser refused to sign")
            } finally {
                signs.remove(id)
            }
        }

        fun signAnswer(id: Int, signature: String?) {
            val bytes = signature?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            signs[id]?.complete(bytes)
        }

        fun hostKeyAnswer(accept: Boolean) {
            hostKeyDecision?.complete(accept)
        }

        fun input(bytes: java.nio.ByteBuffer) {
            val ch = channel ?: return
            lastActivity = System.currentTimeMillis()
            runCatching {
                val buf = ByteArray(bytes.remaining()).also { bytes.get(it) }
                ch.invertedIn.apply { write(buf); flush() }
            }
        }

        fun resize(cols: Int, rows: Int) {
            if (cols !in 10..500 || rows !in 5..200) return
            runCatching { channel?.sendWindowChange(cols, rows) }
        }

        fun close(reason: String) {
            synchronized(this) {
                if (closed) return
                closed = true
            }
            terminals.remove(ws.id)
            signs.values.forEach { it.complete(null) }
            hostKeyDecision?.complete(false)
            runCatching { channel?.close(true) }
            runCatching { ssh?.close(true) }
            logId?.let { runCatching { hosts.logEnd(it, reason) } }
            if (ws.isOpen) {
                runCatching { send(mapOf("type" to "closed", "reason" to reason)) }
                runCatching { ws.close(CloseStatus.NORMAL) }
            }
        }

        private fun status(state: String) = send(mapOf("type" to "status", "state" to state))

        private fun send(msg: Map<String, Any?>) {
            if (ws.isOpen) ws.sendMessage(TextMessage(json.writeValueAsString(msg)))
        }

        private inner class TerminalOutput : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                lastActivity = System.currentTimeMillis()
                if (ws.isOpen) ws.sendMessage(BinaryMessage(b.copyOfRange(off, off + len)))
            }
        }
    }

    private companion object {
        /** Authentication needs one signature; a few more allow for a server that asks again. */
        const val MAX_SIGNS = 4
    }
}
