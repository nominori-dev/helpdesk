package com.nominori.helpdesk.plugin

import com.nominori.helpdesk.plugin.dto.PluginPrincipal
import com.nominori.helpdesk.plugin.service.PluginService
import com.nominori.helpdesk.security.filter.ApiKeyFilter
import com.nominori.helpdesk.web.InternalApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter

/**
 * The plugin API (ADR-0013): stateless, authenticated by the plugin's token. The permissions an admin approved are the
 * authorities, checked at each method with `@PreAuthorize`. Must come before the chain of the rest of `/api`.
 */
@Configuration
class PluginSecurityConfig {
    @Bean
    @Order(-2)
    fun pluginApiFilterChain(http: HttpSecurity, plugins: PluginService): SecurityFilterChain {
        val filter = ApiKeyFilter(
            authenticator = plugins::authenticate,
            credential = { req -> req.getHeader("Authorization")?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")?.trim() },
            authorities = { principal -> listOf("ROLE_PLUGIN") + (principal as PluginPrincipal).permissions.map { it.value } },
        )
        http.securityMatcher("${InternalApi.PLUGIN_PREFIX}/**")
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .addFilterBefore(filter, BasicAuthenticationFilter::class.java)
            .authorizeHttpRequests { it.anyRequest().hasRole("PLUGIN") }
            .exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
        return http.build()
    }
}
