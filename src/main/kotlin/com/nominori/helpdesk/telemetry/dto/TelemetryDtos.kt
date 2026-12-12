package com.nominori.helpdesk.telemetry.dto

import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.model.TelemetrySource
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

data class TelemetrySourceDto(
    val id: Long,
    val projectId: Long,
    val name: String,
    val kind: TelemetryKind,
    val baseUrl: String?,
    val serviceName: String?,
    val scrapeIntervalSeconds: Int,
    /** OTLP: viewers need the viewer token. */
    val needsViewToken: Boolean,
    /** Dashboard panels (frontend-owned JSON), null for the preset layout. */
    val dashboard: String?,
)

fun TelemetrySource.toDto() = TelemetrySourceDto(
    id!!, projectId, name, kind, baseUrl, serviceName, scrapeIntervalSeconds, viewTokenHash != null, dashboard,
)

data class TelemetrySourceSaveRequest(
    @field:NotNull val projectId: Long?,
    @field:NotBlank @field:Size(max = 150) val name: String?,
    @field:NotNull val kind: TelemetryKind?,
    /** Actuator: the application's base URL (…/actuator is appended); Prometheus: the metrics URL. */
    @field:Size(max = 500) val baseUrl: String? = null,
    @field:Size(max = 150) val serviceName: String? = null,
    @field:Min(2) @field:Max(300) val scrapeIntervalSeconds: Int? = null,
)

/** A saved source; [viewToken] is set once, when an OTLP source is created or its token is renewed. */
data class TelemetrySourceSaved(val source: TelemetrySourceDto, val viewToken: String? = null)

data class DashboardSaveRequest(@field:Size(max = 65_536) val dashboard: String?)

/**
 * Opens a live session. [token]: pulled sources send it as the `Authorization` header to the application (a bare
 * value becomes `Bearer <token>`); OTLP sources check it against the viewer token. Kept in memory for the session
 * only.
 */
data class LiveSessionRequest(
    @field:NotNull val sourceId: Long?,
    @field:Size(max = 4096) val token: String? = null,
)

data class LiveSessionDto(val id: String)

// --- live events (Server-Sent Events) ---------------------------------------------------------------------------

data class MetricSample(val name: String, val labels: Map<String, String>, val value: Double)

/** One scrape: [types] maps metric family names to counter/gauge/histogram/summary/untyped. */
data class MetricsEvent(val at: Long, val types: Map<String, String>, val samples: List<MetricSample>)

data class LogLine(
    /** Epoch millis when known. */
    val at: Long?,
    val level: String?,
    val text: String,
    val service: String? = null,
    val attributes: Map<String, String>? = null,
)

data class LogsEvent(val lines: List<LogLine>)

data class HealthEvent(val at: Long, val status: String)

/** A failed scrape: [part] is metrics, logs or health. */
data class ScrapeErrorEvent(val part: String, val message: String)
