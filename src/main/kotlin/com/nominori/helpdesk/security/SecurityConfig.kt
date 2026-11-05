package com.nominori.helpdesk.security

import com.nominori.helpdesk.project.ProjectService
import com.nominori.helpdesk.ui.LoginView
import com.vaadin.flow.spring.security.VaadinSecurityConfigurer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.factory.PasswordEncoderFactories
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter

@Configuration
class SecurityConfig {

    /** Delegating encoder: BCrypt by default, hashes are prefixed ({bcrypt}...) so algorithms can be upgraded later. */
    @Bean
    fun passwordEncoder(): PasswordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder()

    /** Machine API: stateless, API-key authenticated, no CSRF/session. */
    @Bean
    @Order(1)
    fun apiFilterChain(http: HttpSecurity, projects: ProjectService): SecurityFilterChain {
        http.securityMatcher("/api/**")
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .addFilterBefore(ApiKeyFilter(projects), BasicAuthenticationFilter::class.java)
            .authorizeHttpRequests { it.anyRequest().hasRole("REPORTER") }
            .exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
        return http.build()
    }

    /** Web UI: form login, session based. Must stay last (no request matcher). */
    @Bean
    @Order(2)
    fun vaadinFilterChain(http: HttpSecurity): SecurityFilterChain {
        http.with(VaadinSecurityConfigurer.vaadin()) { it.loginView(LoginView::class.java) }
        return http.build()
    }
}
