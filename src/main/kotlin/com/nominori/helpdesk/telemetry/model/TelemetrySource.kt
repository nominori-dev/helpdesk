package com.nominori.helpdesk.telemetry.model

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

/** How live telemetry of a source is obtained (ADR-0008). */
enum class TelemetryKind(val pulled: Boolean) {
    /** Spring Boot Actuator: `/actuator/prometheus`, `/actuator/logfile` (tailed), `/actuator/health`. */
    SPRING_ACTUATOR(true),

    /** Any Prometheus text endpoint: [TelemetrySource.baseUrl] is the full metrics URL. */
    PROMETHEUS(true),

    /** The application pushes OTLP/HTTP logs to the public API with its project's API key. */
    OTLP_PUSH(false),
}

/**
 * An application to watch. Configuration only (ADR-0008). Monitored sources keep recent logs in memory (ADR-0010);
 * performance figures go to an optional Prometheus (ADR-0014).
 */
@Entity
@Table(name = "telemetry_source")
class TelemetrySource(
    /** Plain id so this slice does not depend on project entities. */
    @Column(name = "project_id", nullable = false)
    var projectId: Long,
    @Column(nullable = false)
    var name: String,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var kind: TelemetryKind,
    @Column(name = "base_url")
    var baseUrl: String? = null,
    /** OTLP: only logs whose `service.name` matches (null: every service of the project). */
    @Column(name = "service_name")
    var serviceName: String? = null,
    @Column(name = "scrape_interval_seconds", nullable = false)
    var scrapeIntervalSeconds: Int = 5,
    /** OTLP: SHA-256 (hex) of the viewer token; the token itself lives only in browser vaults (ADR-0007). */
    @Column(name = "view_token_hash")
    var viewTokenHash: String? = null,
    /** Watched by the backend itself, without a viewer (ADR-0010): recent logs are kept in memory. */
    @Column(nullable = false)
    var monitored: Boolean = false,
    /** Pulled sources: `Authorization` value for background monitoring and performance measuring, encrypted with SecretCipher. */
    @Column(name = "monitor_credential")
    var monitorCredential: String? = null,
    /** Opaque JSON owned by the frontend: the panels of the source's dashboard. */
    @Column(columnDefinition = "TEXT")
    var dashboard: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
