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
    /** Watched by the backend in the background (ADR-0010); its recent logs are available to agents. */
    val monitored: Boolean = false,
    /** Pulled sources: a monitoring credential is stored (it is never returned). */
    val hasMonitorCredential: Boolean = false,
    /** Helpdesk can read metrics from it: performance can be measured (ADR-0014). */
    val hasMetrics: Boolean = false,
)

fun TelemetrySource.toDto() = TelemetrySourceDto(
    id!!, projectId, name, kind, baseUrl, serviceName, scrapeIntervalSeconds, viewTokenHash != null, dashboard,
    monitored, monitorCredential != null, kind.pulled,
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

// --- background monitoring (ADR-0010) ---------------------------------------------------------------------------

/**
 * Switches background monitoring of a source. [credential] (pulled sources): the `Authorization` value for the
 * application, stored encrypted; null keeps the stored one, blank removes it.
 */
data class MonitoringRequest(
    @field:NotNull val enabled: Boolean?,
    @field:Size(max = 4096) val credential: String? = null,
)

data class MonitorStatusDto(
    val monitored: Boolean,
    val running: Boolean,
    /** UP, DOWN, UNREACHABLE ... of the last check; null before the first one or for OTLP sources. */
    val health: String?,
    val healthAt: Long?,
    /** Failing parts (logs, health) and their last error. */
    val errors: Map<String, String>,
    val bufferedLines: Int,
    val oldestLineAt: Long?,
    val startedAt: Long?,
)

/** A buffered log line: [receivedAt] is when the backend got it, [at] the application's own time when known. */
data class MonitoredLogLine(
    val receivedAt: Long,
    val at: Long?,
    val level: String?,
    val text: String,
    val service: String? = null,
    val attributes: Map<String, String>? = null,
)

/** Filters for buffered logs: [minLevel] TRACE..FATAL, [contains] case-insensitive text, [since] epoch millis. */
data class LogQuery(val minLevel: String? = null, val contains: String? = null, val since: Long? = null, val limit: Int = 100)

/** Newest-last lines matching a [LogQuery]; [matched] counts all matches before the limit was applied. */
data class RecentLogsDto(val sourceId: Long, val lines: List<MonitoredLogLine>, val matched: Int, val buffered: Int)

// --- reading metrics for other slices (ADR-0014) ----------------------------------------------------------------

/** Why metrics could not be read. [applicationDown]: the application's fault, not a matter of configuration. */
enum class ScrapeProblem(val applicationDown: Boolean) {
    /** No answer in time. */
    TIMEOUT(true),
    UNREACHABLE(true),
    /** An HTTP error other than those below. */
    HTTP_ERROR(true),
    /** 401 or 403: the stored credential is missing or not accepted. */
    UNAUTHORIZED(false),
    /** 404: the metrics endpoint is not exposed. */
    NOT_FOUND(false),
    TOO_LARGE(false),
    /** The endpoint answers without any of the wanted metrics. */
    NO_METRICS(false),
    /** The stored credential cannot be decrypted: `helpdesk.secret-key` has changed. */
    CREDENTIAL_UNREADABLE(false),
    INVALID_ADDRESS(false),
}

/** [message] is safe to show and log: it never contains the credential. */
class ScrapeException(val problem: ScrapeProblem, message: String) : RuntimeException(message)
