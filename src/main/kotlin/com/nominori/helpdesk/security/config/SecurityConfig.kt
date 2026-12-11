package com.nominori.helpdesk.security.config

import com.nominori.helpdesk.security.filter.ApiKeyAuthenticator
import com.nominori.helpdesk.security.filter.ApiKeyFilter
import com.nominori.helpdesk.security.filter.LoginThrottle
import com.nominori.helpdesk.security.filter.LoginThrottleFilter
import com.nominori.helpdesk.security.ui.LoginView
import com.nominori.helpdesk.web.InternalApi
import com.vaadin.flow.spring.security.VaadinSecurityConfigurer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.factory.PasswordEncoderFactories
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler
import org.springframework.security.web.savedrequest.NullRequestCache
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter

/** `@PreAuthorize("hasRole('ADMIN')")` guards admin-only internal endpoints; Vaadin views keep `@RolesAllowed`. */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

    /** Delegating encoder: BCrypt by default, hashes are prefixed ({bcrypt}...) so algorithms can be upgraded later. */
    @Bean
    fun passwordEncoder(): PasswordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder()

    /** Machine API: stateless, API-key authenticated, no CSRF/session. */
    @Bean
    @Order(1)
    fun apiFilterChain(http: HttpSecurity, authenticator: ApiKeyAuthenticator): SecurityFilterChain {
        http.securityMatcher("/api/**")
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .addFilterBefore(ApiKeyFilter(authenticator), BasicAuthenticationFilter::class.java)
            .authorizeHttpRequests { it.anyRequest().hasRole("REPORTER") }
            .exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
        return http.build()
    }

    /**
     * Internal API for the admin frontend (ADR-0001): session cookie, SPA-style CSRF (XSRF-TOKEN cookie echoed in the
     * X-XSRF-TOKEN header), JSON login at /auth/login, 401/403 instead of redirects.
     */
    @Bean
    @Order(2)
    fun internalApiFilterChain(http: HttpSecurity, csrf: InternalCsrf): SecurityFilterChain {
        val p = InternalApi.PREFIX
        http.securityMatcher("$p/**")
            .csrf { it.spa(); it.csrfTokenRepository(csrf.repository) }
            .authorizeHttpRequests {
                it.requestMatchers(HttpMethod.POST, "$p/auth/login").permitAll()
                    .requestMatchers(HttpMethod.GET, "$p/auth/csrf").permitAll()
                    .anyRequest().authenticated()
            }
            .requestCache { it.requestCache(NullRequestCache()) }
            .exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
            .logout { it.logoutUrl("$p/auth/logout").logoutSuccessHandler(HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)) }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
        return http.build()
    }

    /** Web UI: form login, session based. Must stay last (no request matcher). */
    @Bean
    @Order(3)
    fun vaadinFilterChain(http: HttpSecurity, throttle: LoginThrottle): SecurityFilterChain {
        // Static accent-palette stylesheet must load for anonymous visitors too (login page), otherwise
        // it is redirected to the login form and the palette never applies.
        // /error must be reachable too: error dispatches of /api/** (400 validation, 413 ...) land here, and
        // without it API clients would be redirected to the login form instead of seeing the real status.
        // OpenAPI docs/Swagger UI (enabled in dev only) are for logged-in users, never anonymous.
        http.authorizeHttpRequests {
            it.requestMatchers("/palettes.css", "/error").permitAll()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").authenticated()
        }
        http.addFilterBefore(LoginThrottleFilter(throttle), UsernamePasswordAuthenticationFilter::class.java)
        http.with(VaadinSecurityConfigurer.vaadin()) { it.loginView(LoginView::class.java) }
        return http.build()
    }
}
