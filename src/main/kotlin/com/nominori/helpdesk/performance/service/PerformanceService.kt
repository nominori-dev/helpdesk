package com.nominori.helpdesk.performance.service

import com.nominori.helpdesk.performance.dto.PerformanceData
import com.nominori.helpdesk.performance.dto.PerformanceReportDto
import com.nominori.helpdesk.performance.dto.PerformanceReportInfo
import com.nominori.helpdesk.performance.dto.PerformanceReportRequest
import com.nominori.helpdesk.performance.dto.PerformanceSourceDto
import com.nominori.helpdesk.performance.dto.PerformanceStatusDto
import com.nominori.helpdesk.performance.model.PerformanceCollection
import com.nominori.helpdesk.performance.model.PerformanceReport
import com.nominori.helpdesk.performance.prometheus.PrometheusClient
import com.nominori.helpdesk.performance.prometheus.PrometheusTargets
import com.nominori.helpdesk.performance.repository.PerformanceCollectionRepository
import com.nominori.helpdesk.performance.repository.PerformanceReportRepository
import com.nominori.helpdesk.performance.service.PerformanceFigures.Companion.MINUTE_MS
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceDto
import com.nominori.helpdesk.telemetry.service.TelemetryService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Measuring of telemetry sources and reports about them (ADR-0014). Admins only; see the controller. Not
 * transactional: Prometheus is asked in between, and that must not hold a database connection.
 */
@Service
class PerformanceService(
    private val telemetry: TelemetryService,
    private val targets: PrometheusTargets,
    private val prometheus: PrometheusClient,
    private val figures: PerformanceFigures,
    private val collections: PerformanceCollectionRepository,
    private val reports: PerformanceReportRepository,
    private val props: PerformanceProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun status() = PerformanceStatusDto(props.enabled, props.enabled && prometheus.ready())

    fun sources(): List<PerformanceSourceDto> {
        val measured = collections.findAll().associateBy { it.sourceId }
        return telemetry.list().map { it.toDto(measured[it.id]) }
    }

    /** Switches measuring of a source. What was measured stays in Prometheus until it expires there. */
    fun setMeasuring(sourceId: Long, enabled: Boolean, username: String): PerformanceSourceDto {
        val source = telemetry.get(sourceId)
        var collection = collections.findById(sourceId).orElse(null)
        if (enabled && collection == null) {
            checkEnabled()
            require(source.hasMetrics) { "OpenTelemetry sources send logs only; performance cannot be measured" }
            check(collections.count() < props.maxSources) {
                "At most ${props.maxSources} sources can be measured at once; stop another one first"
            }
            collection = collections.save(PerformanceCollection(sourceId, System.currentTimeMillis(), username))
            log.info("Measuring of telemetry source {} started by {}", sourceId, username)
        } else if (!enabled && collection != null) {
            collections.deleteById(sourceId)
            targets.forget(sourceId)
            collection = null
            log.info("Measuring of telemetry source {} stopped by {}", sourceId, username)
        }
        return source.toDto(collection)
    }

    /** The figures of `[from, to)`, limited to finished minutes. */
    fun measure(sourceId: Long, from: Long, to: Long): PerformanceData {
        checkEnabled()
        telemetry.get(sourceId)
        val start = minuteOf(from)
        val end = minuteOf(minOf(to, System.currentTimeMillis()))
        require(start >= 0 && end > start) { "The period must contain at least one full minute in the past" }
        require(end - start <= MAX_PERIOD_MS) { "The period can be at most 7 days" }
        return figures.of(sourceId, start, end)
    }

    fun reports(): List<PerformanceReportInfo> = reports.findAllByOrderByCreatedAtDescIdDesc().map { it.info() }

    fun report(id: Long): PerformanceReportDto {
        checkEnabled()
        val r = reports.findById(id).orElseThrow { NoSuchElementException("Performance report not found") }
        return PerformanceReportDto(r.info(), figures.of(r.sourceId, r.from, r.to))
    }

    fun createReport(req: PerformanceReportRequest, username: String): PerformanceReportDto {
        val sourceId = req.sourceId!!
        val data = measure(sourceId, req.from!!, req.to!!)
        check(data.summary.measuredMinutes > 0) { "Nothing was measured in this period" }
        check(reports.countBySourceId(sourceId) < props.maxReportsPerSource) {
            "A source can have at most ${props.maxReportsPerSource} reports; delete an old one first"
        }
        val saved = reports.save(PerformanceReport(sourceId, req.title!!.trim(), data.from, data.to, System.currentTimeMillis(), username))
        return PerformanceReportDto(saved.info(), data)
    }

    fun deleteReport(id: Long) {
        if (!reports.existsById(id)) throw NoSuchElementException("Performance report not found")
        reports.deleteById(id)
    }

    private fun checkEnabled() = check(props.enabled) { "Performance measuring is not enabled on this server" }

    private fun minuteOf(at: Long) = Math.floorDiv(at, MINUTE_MS) * MINUTE_MS

    private fun PerformanceReport.info() = PerformanceReportInfo(id!!, sourceId, title, from, to, createdAt, createdBy)

    private fun TelemetrySourceDto.toDto(c: PerformanceCollection?): PerformanceSourceDto {
        val status = if (c == null) null else targets.status(id)
        return PerformanceSourceDto(
            id, projectId, name, hasMetrics, c != null, c?.startedAt, c?.startedBy,
            status?.lastSuccessAt, status?.problem, status?.detail,
        )
    }

    private companion object {
        const val MAX_PERIOD_MS = 7L * 24 * 3_600_000
    }
}
