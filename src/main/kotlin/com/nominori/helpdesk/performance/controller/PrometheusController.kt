package com.nominori.helpdesk.performance.controller

import com.nominori.helpdesk.performance.prometheus.PrometheusTargets
import com.nominori.helpdesk.performance.prometheus.TargetGroup
import com.nominori.helpdesk.performance.service.PerformanceProperties
import com.nominori.helpdesk.web.InternalApi
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter
import org.springframework.security.web.savedrequest.NullRequestCache
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.filter.OncePerRequestFilter
import java.security.MessageDigest

/** Read by Prometheus on the internal port (ADR-0014): service discovery and the figures of each measured source. */
@RestController
@RequestMapping(InternalApi.PROMETHEUS_PREFIX)
class PrometheusController(private val targets: PrometheusTargets) {

    @GetMapping("/targets")
    fun targets(req: HttpServletRequest): List<TargetGroup> = targets.list(req.scheme, "${req.serverName}:${req.serverPort}")

    @GetMapping("/targets/{id}", produces = ["text/plain;version=0.0.4;charset=utf-8"])
    fun figures(@PathVariable id: Long): String = targets.read(id)
}

@Configuration
class PrometheusSecurityConfig {

    /** Only the token shared with Prometheus opens these paths; a user's session does not. */
    @Bean
    @Order(-2)
    fun prometheusFilterChain(http: HttpSecurity, props: PerformanceProperties): SecurityFilterChain {
        http.securityMatcher("${InternalApi.PROMETHEUS_PREFIX}/**")
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .addFilterBefore(PrometheusTokenFilter(props), BasicAuthenticationFilter::class.java)
            .authorizeHttpRequests { it.anyRequest().permitAll() }
            .requestCache { it.requestCache(NullRequestCache()) }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
            .logout { it.disable() }
        return http.build()
    }
}

/** 404 while the feature is off, 401 without the right token. */
class PrometheusTokenFilter(private val props: PerformanceProperties) : OncePerRequestFilter() {
    private val expected = "Bearer ${props.prometheusToken}".toByteArray()

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        when {
            !props.enabled -> res.sendError(HttpServletResponse.SC_NOT_FOUND)
            !MessageDigest.isEqual(req.getHeader("Authorization").orEmpty().toByteArray(), expected) ->
                res.sendError(HttpServletResponse.SC_UNAUTHORIZED)
            else -> chain.doFilter(req, res)
        }
    }
}
