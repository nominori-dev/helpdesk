package com.nominori.helpdesk.performance.prometheus

import com.nominori.helpdesk.performance.repository.PerformanceCollectionRepository
import com.nominori.helpdesk.telemetry.dto.ScrapeException
import com.nominori.helpdesk.telemetry.dto.ScrapeProblem
import com.nominori.helpdesk.telemetry.service.TelemetryService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap

/** One entry of Prometheus' HTTP service discovery. */
data class TargetGroup(val targets: List<String>, val labels: Map<String, String>)

/** How the last reading of a source went. */
data class ReadingStatus(val lastSuccessAt: Long?, val problem: ScrapeProblem?, val detail: String?)

/** What Prometheus reads from Helpdesk: the measured sources and the current figures of each (ADR-0014). */
@Component
class PrometheusTargets(
    private val telemetry: TelemetryService,
    private val collections: PerformanceCollectionRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val statuses = ConcurrentHashMap<Long, ReadingStatus>()

    fun status(sourceId: Long): ReadingStatus? = statuses[sourceId]

    fun forget(sourceId: Long) { statuses.remove(sourceId) }

    /** [address] and [scheme] are how Prometheus reached Helpdesk. */
    fun list(scheme: String, address: String): List<TargetGroup> {
        val measured = collections.findAll().map { it.sourceId }.toSet()
        statuses.keys.retainAll(measured)
        return telemetry.list().filter { it.id in measured && it.hasMetrics }.map {
            TargetGroup(
                listOf(address),
                mapOf(
                    "__scheme__" to scheme, "__metrics_path__" to "/prometheus/targets/${it.id}",
                    "instance" to "source-${it.id}", "source" to it.id.toString(),
                    // A changed URL is another application: its counters must not continue the old ones.
                    "target" to HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(it.baseUrl.orEmpty().toByteArray()), 0, 4),
                ),
            )
        }
    }

    /** Reads the application now. Problems of its configuration give an empty answer and are kept for the admin. */
    fun read(sourceId: Long): String {
        if (!collections.existsById(sourceId)) throw NoSuchElementException("Source is not measured")
        val before = statuses[sourceId]
        try {
            val figures = AppFigures(telemetry.scrapeMetrics(sourceId, AppFigures.METRICS))
            if (figures.tooManyEndpoints) throw ScrapeException(ScrapeProblem.TOO_LARGE, "More than ${AppFigures.MAX_ENDPOINTS} endpoints")
            statuses[sourceId] = ReadingStatus(System.currentTimeMillis(), null, null)
            if (before?.problem != null) log.info("Performance of telemetry source {} is measured again", sourceId)
            return AppFigures.up(true) + figures.toText()
        } catch (e: ScrapeException) {
            statuses[sourceId] = ReadingStatus(before?.lastSuccessAt, e.problem, e.message)
            if (before?.problem != e.problem) log.info("Performance of telemetry source {} cannot be measured: {}", sourceId, e.message)
            return if (e.problem.applicationDown) AppFigures.up(false) else ""
        }
    }
}
