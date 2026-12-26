package com.nominori.helpdesk.performance.dto

import com.nominori.helpdesk.telemetry.dto.ScrapeProblem
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

/** A telemetry source and whether its performance is measured (ADR-0014). Times are epoch milliseconds. */
data class PerformanceSourceDto(
    val sourceId: Long,
    val projectId: Long,
    val name: String,
    /** False for sources without metrics (OTLP push). */
    val supported: Boolean,
    val measuring: Boolean,
    val startedAt: Long?,
    val startedBy: String?,
    val lastSuccessAt: Long?,
    /** Why the last reading failed; null when it succeeded or there was none yet. */
    val problem: ScrapeProblem?,
    /** Technical detail of [problem], e.g. `HTTP 503`. */
    val problemDetail: String?,
)

/** Whether performance can be measured on this server. */
data class PerformanceStatusDto(
    /** False: Prometheus is not configured (ADR-0014). */
    val enabled: Boolean,
    /** Prometheus answers. */
    val prometheusReady: Boolean,
)

data class MeasuringRequest(@field:NotNull val enabled: Boolean?)

/** A report over `[from, to)`; both are rounded down to the minute and [to] is at most now. */
data class PerformanceReportRequest(
    @field:NotNull val sourceId: Long?,
    @field:NotBlank @field:Size(max = 150) val title: String?,
    @field:NotNull val from: Long?,
    @field:NotNull val to: Long?,
)

data class PerformanceReportInfo(
    val id: Long, val sourceId: Long, val title: String, val from: Long, val to: Long, val createdAt: Long, val createdBy: String,
)

/** A report with its figures; without measurements when Prometheus has deleted them by now. */
data class PerformanceReportDto(val info: PerformanceReportInfo, val data: PerformanceData)

/** Figures of a period. Durations are seconds, shares are 0..1, sizes bytes. Null: not reported by the application. */
data class PerformanceSummary(
    /** Minutes with measurements, of [totalMinutes] in the period. */
    val measuredMinutes: Int,
    val totalMinutes: Int,
    /** Share of readings the application answered. */
    val availability: Double?,
    val restarts: Int,
    val requests: Long?,
    val requestRate: Double?,
    /** Request rate of the busiest minute. */
    val requestRatePeak: Double?,
    val clientErrors: Long?,
    val serverErrors: Long?,
    /** Share of requests answered with 5xx. */
    val errorRate: Double?,
    val latencyAvg: Double?,
    /** Percentiles need histogram buckets from the application. */
    val latencyP50: Double?,
    val latencyP95: Double?,
    val latencyP99: Double?,
    val latencyMax: Double?,
    val cpuAvg: Double?,
    val cpuMax: Double?,
    val heapAvg: Double?,
    val heapMax: Double?,
    val heapLimit: Double?,
    /** Share of time spent in garbage collection pauses. */
    val gcShare: Double?,
    val threadsMax: Double?,
    val dbActiveMax: Double?,
    /** Most threads waiting for a database connection at once. */
    val dbPendingMax: Double?,
    val dbLimit: Double?,
    val errorLogs: Long?,
)

/** Chart values of the [PerformanceData.stepSeconds] from [at]; all null when nothing was measured. */
data class PerformancePoint(
    val at: Long,
    val requestRate: Double?,
    val errorRate: Double?,
    val latencyAvg: Double?,
    val latencyP95: Double?,
    val cpu: Double?,
    val heap: Double?,
    val gcShare: Double?,
    val threads: Double?,
    val dbActive: Double?,
)

/** [method] and [uri] are `*` for all endpoints not listed. [timeShare]: part of all response time. */
data class PerformanceEndpoint(
    val method: String,
    val uri: String,
    val requests: Long,
    val errors: Long,
    val latencyAvg: Double?,
    val latencyMax: Double,
    val timeShare: Double,
)

/** The measurements of a period, calculated from Prometheus. */
data class PerformanceData(
    val from: Long,
    val to: Long,
    val stepSeconds: Int,
    val summary: PerformanceSummary,
    /** The same figures for the period of equal length before; null when nothing was measured then. */
    val previous: PerformanceSummary?,
    val points: List<PerformancePoint>,
    /** By total response time, largest first. */
    val endpoints: List<PerformanceEndpoint>,
)
