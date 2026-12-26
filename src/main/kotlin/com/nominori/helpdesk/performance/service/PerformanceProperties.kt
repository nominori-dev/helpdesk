package com.nominori.helpdesk.performance.service

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import java.net.URI

/** `helpdesk.performance.*` (ADR-0014). Without [prometheusUrl] the feature is off. */
@ConfigurationProperties("helpdesk.performance")
data class PerformanceProperties(
    val prometheusUrl: String = "",
    /** Bearer token Prometheus sends when it reads Helpdesk. */
    val prometheusToken: String = "",
    val maxSources: Int = 20,
    val maxReportsPerSource: Int = 100,
) {
    val enabled get() = prometheusUrl.isNotBlank()

    init {
        if (enabled) {
            require(runCatching { URI.create(prometheusUrl.trim()) }.getOrNull()?.scheme in setOf("http", "https")) {
                "helpdesk.performance.prometheus-url (env HELPDESK_PROMETHEUS_URL) must be an http(s) URL"
            }
            require(prometheusToken.length >= 16) {
                "helpdesk.performance.prometheus-token (env HELPDESK_PROMETHEUS_TOKEN) must have at least 16 characters"
            }
        }
    }
}

@Configuration
@EnableConfigurationProperties(PerformanceProperties::class)
class PerformanceConfig
