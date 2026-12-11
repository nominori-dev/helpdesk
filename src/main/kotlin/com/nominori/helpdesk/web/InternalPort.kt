package com.nominori.helpdesk.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.apache.catalina.connector.Connector
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory
import org.springframework.boot.web.server.WebServerFactoryCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Network separation of the internal API (ADR-0001): when `helpdesk.internal-api.port` is > 0, Tomcat opens a second
 * connector on that port and the internal API answers only there. The public reverse proxy forwards only the main
 * port. With 0 (default for dev/test) the internal API is served on the main port.
 */
@Configuration
class InternalPortConfig(@Value("\${helpdesk.internal-api.port:0}") private val port: Int) {

    @Bean
    fun internalConnectorCustomizer() = WebServerFactoryCustomizer<TomcatServletWebServerFactory> { factory ->
        if (port > 0) factory.addAdditionalConnectors(Connector().also { it.port = port })
    }
}

/** Runs before Spring Security, so the internal API on the public port is a plain 404, not a 401 that reveals it. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class InternalPortFilter(@Value("\${helpdesk.internal-api.port:0}") private val port: Int) : OncePerRequestFilter() {

    override fun shouldNotFilter(req: HttpServletRequest) =
        port <= 0 || !req.requestURI.removePrefix(req.contextPath).startsWith(InternalApi.PREFIX)

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        if (req.localPort != port) res.sendError(HttpServletResponse.SC_NOT_FOUND) else chain.doFilter(req, res)
    }
}
