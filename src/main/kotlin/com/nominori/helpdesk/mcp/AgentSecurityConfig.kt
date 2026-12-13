package com.nominori.helpdesk.mcp

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.savedrequest.NullRequestCache

/**
 * Agent endpoints (ADR-0011): stateless, no session and no CSRF. The MCP endpoint authenticates bearer tokens
 * itself; the OAuth endpoints are public by design (metadata, registration, authorize redirect, token exchange).
 * The consent step runs in the web UI on the internal API, with the user's session.
 */
@Configuration
@EnableScheduling
class AgentSecurityConfig {

    @Bean
    @Order(-1)
    fun agentFilterChain(http: HttpSecurity): SecurityFilterChain {
        http.securityMatcher("/mcp", "/mcp/**", "/oauth/**", "/.well-known/oauth-protected-resource/**",
            "/.well-known/oauth-protected-resource", "/.well-known/oauth-authorization-server/**",
            "/.well-known/oauth-authorization-server")
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { it.anyRequest().permitAll() }
            .requestCache { it.requestCache(NullRequestCache()) }
            .securityContext { it.disable() }
            .anonymous { it.disable() }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
            .logout { it.disable() }
        return http.build()
    }
}
