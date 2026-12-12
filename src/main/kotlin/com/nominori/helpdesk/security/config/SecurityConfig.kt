package com.nominori.helpdesk.security.config

import com.nominori.helpdesk.security.filter.ApiKeyAuthenticator
import com.nominori.helpdesk.security.filter.ApiKeyFilter
import com.nominori.helpdesk.web.InternalApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.factory.PasswordEncoderFactories
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler
import org.springframework.security.web.savedrequest.NullRequestCache
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter

/**
 * The backend is API-only (ADR-0001, ADR-0005): the admin frontend is a separate SPA. `@PreAuthorize("hasRole('ADMIN')")`
 * guards admin-only internal endpoints.
 */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

    /** Delegating encoder: BCrypt by default, hashes are prefixed ({bcrypt}...) so algorithms can be upgraded later. */
    @Bean
    fun passwordEncoder(): PasswordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder()

    /**
     * Issue tracker webhooks (ADR-0006): stateless, no API key and no CSRF. Each delivery is authenticated by its
     * controller against the connection's webhook secret.
     */
    @Bean
    @Order(0)
    fun webhookFilterChain(http: HttpSecurity): SecurityFilterChain {
        http.securityMatcher("${InternalApi.PUBLIC_PREFIX}/v1/hooks/**")
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { it.requestMatchers(HttpMethod.POST, "${InternalApi.PUBLIC_PREFIX}/v1/hooks/*").permitAll().anyRequest().denyAll() }
            .requestCache { it.requestCache(NullRequestCache()) }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
        return http.build()
    }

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

    /**
     * Everything else. Must stay last (no request matcher). `/error` stays reachable so error dispatches of the APIs
     * (400 validation, 413 ...) keep their real status; health and info answer on the management port; OpenAPI docs
     * and Swagger UI (dev only) need an internal API session; any other path is refused.
     */
    @Bean
    @Order(3)
    fun fallbackFilterChain(http: HttpSecurity): SecurityFilterChain {
        http.authorizeHttpRequests {
            it.requestMatchers("/error").permitAll()
                // only reachable on the management port (management.server.port), never published
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").authenticated()
                .anyRequest().denyAll()
        }
            .exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
            .requestCache { it.requestCache(NullRequestCache()) }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
        return http.build()
    }
}
