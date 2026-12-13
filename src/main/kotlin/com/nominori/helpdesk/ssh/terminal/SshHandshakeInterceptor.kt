package com.nominori.helpdesk.ssh.terminal

import com.nominori.helpdesk.ssh.WhenSshEnabled
import org.springframework.http.HttpStatus
import org.springframework.http.server.ServerHttpRequest
import org.springframework.http.server.ServerHttpResponse
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Component
import org.springframework.web.socket.WebSocketHandler
import org.springframework.web.socket.server.HandshakeInterceptor
import org.springframework.web.util.WebUtils

/** Opens the terminal WebSocket only for a same-origin admin holding a ticket they were issued (ADR-0009). */
@Component
@WhenSshEnabled
class SshHandshakeInterceptor(private val tickets: SshTickets) : HandshakeInterceptor {

    override fun beforeHandshake(
        request: ServerHttpRequest, response: ServerHttpResponse, wsHandler: WebSocketHandler, attributes: MutableMap<String, Any>,
    ): Boolean {
        val auth = request.principal as? Authentication
        // Spring's own origin check runs after this interceptor; check first so a foreign page cannot burn a ticket
        if (auth == null || !WebUtils.isSameOrigin(request) || auth.authorities.none { it.authority == "ROLE_ADMIN" }) {
            response.setStatusCode(HttpStatus.FORBIDDEN)
            return false
        }
        val ticket = tickets.redeem(request.uri.path.substringAfterLast('/'), auth.name)
        if (ticket == null) {
            response.setStatusCode(HttpStatus.NOT_FOUND)
            return false
        }
        attributes[TICKET] = ticket
        request.remoteAddress?.address?.hostAddress?.let { attributes[CLIENT_IP] = it }
        return true
    }

    override fun afterHandshake(request: ServerHttpRequest, response: ServerHttpResponse, wsHandler: WebSocketHandler, exception: Exception?) {}

    companion object {
        const val TICKET = "sshTicket"
        const val CLIENT_IP = "sshClientIp"
    }
}
