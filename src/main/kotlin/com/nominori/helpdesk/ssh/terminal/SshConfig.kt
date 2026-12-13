package com.nominori.helpdesk.ssh.terminal

import com.nominori.helpdesk.ssh.WhenSshEnabled
import com.nominori.helpdesk.web.InternalApi
import org.apache.sshd.client.SshClient
import org.apache.sshd.client.auth.pubkey.UserAuthPublicKeyFactory
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver
import org.apache.sshd.common.keyprovider.KeyIdentityProvider
import org.apache.sshd.server.forward.RejectAllForwardingFilter
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.web.socket.config.annotation.EnableWebSocket
import org.springframework.web.socket.config.annotation.WebSocketConfigurer
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry

@Configuration
@WhenSshEnabled
@EnableWebSocket
class SshConfig(private val handler: SshTerminalHandler, private val handshake: SshHandshakeInterceptor) : WebSocketConfigurer {

    /** Same-origin only (no allowed origins configured), opened with a ticket from `POST /ssh/sessions`. */
    override fun registerWebSocketHandlers(registry: WebSocketHandlerRegistry) {
        registry.addHandler(handler, "${InternalApi.PREFIX}/ssh/terminal/*").addInterceptors(handshake)
    }
}

@Configuration
@WhenSshEnabled
@EnableScheduling
@EnableConfigurationProperties(SshProperties::class)
class SshClientConfig {
    /**
     * The MINA client: public-key authentication through the browser agent only, no keys, config files or
     * passwords of the server process, no forwarding of any kind.
     */
    @Bean(initMethod = "start", destroyMethod = "stop")
    fun sshClient(): SshClient {
        LoggerFactory.getLogger(SshClientConfig::class.java)
            .warn("Web SSH is deprecated and pending a security review (ADR-0009); disable it with helpdesk.ssh.enabled=false")
        return SshClient.setUpDefaultClient().apply {
            hostConfigEntryResolver = HostConfigEntryResolver.EMPTY
            keyIdentityProvider = KeyIdentityProvider.EMPTY_KEYS_PROVIDER
            userAuthFactories = listOf(UserAuthPublicKeyFactory.INSTANCE)
            agentFactory = BrowserAgentFactory
            forwardingFilter = RejectAllForwardingFilter.INSTANCE
            serverKeyVerifier = TrustOnFirstUse
        }
    }
}
