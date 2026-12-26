package com.nominori.helpdesk.telemetry.service

import com.nominori.helpdesk.crypto.service.SecretCipher
import com.nominori.helpdesk.project.event.ProjectDeletingEvent
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.telemetry.dto.LogQuery
import com.nominori.helpdesk.telemetry.dto.MetricSample
import com.nominori.helpdesk.telemetry.dto.MonitorStatusDto
import com.nominori.helpdesk.telemetry.dto.MonitoredLogLine
import com.nominori.helpdesk.telemetry.dto.MonitoringRequest
import com.nominori.helpdesk.telemetry.dto.RecentLogsDto
import com.nominori.helpdesk.telemetry.dto.ScrapeException
import com.nominori.helpdesk.telemetry.dto.ScrapeProblem
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceDto
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaveRequest
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaved
import com.nominori.helpdesk.telemetry.dto.toDto
import com.nominori.helpdesk.telemetry.live.AppClient
import com.nominori.helpdesk.telemetry.live.AppHttpException
import com.nominori.helpdesk.telemetry.live.AppMonitors
import com.nominori.helpdesk.telemetry.live.LiveSessions
import com.nominori.helpdesk.telemetry.live.OtlpLogLine
import com.nominori.helpdesk.telemetry.live.PrometheusText
import com.nominori.helpdesk.telemetry.live.scrapeError
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.model.TelemetrySource
import com.nominori.helpdesk.telemetry.repository.TelemetrySourceRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.net.URI
import java.net.http.HttpTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.HexFormat

/** Viewer token does not match the source's. */
class ViewTokenException : RuntimeException("Wrong viewer token")

/** Telemetry sources (configuration), live sessions on them (ADR-0008) and background monitoring (ADR-0010). */
@Service
class TelemetryService(
    private val sources: TelemetrySourceRepository,
    private val projects: ProjectService,
    private val live: LiveSessions,
    private val monitors: AppMonitors,
    private val cipher: SecretCipher,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val random = SecureRandom()

    @Transactional(readOnly = true)
    fun list(): List<TelemetrySourceDto> = sources.findAllByOrderByNameAsc().map { it.toDto() }

    /** Sources of the given projects (all when [projectIds] is null). */
    @Transactional(readOnly = true)
    fun list(projectIds: Set<Long>?): List<TelemetrySourceDto> =
        sources.findAllByOrderByNameAsc().filter { projectIds == null || it.projectId in projectIds }.map { it.toDto() }

    @Transactional(readOnly = true)
    fun get(id: Long): TelemetrySourceDto = find(id).toDto()

    @Transactional
    fun create(req: TelemetrySourceSaveRequest): TelemetrySourceSaved {
        val source = TelemetrySource(req.projectId!!, "", req.kind!!)
        apply(source, req)
        val token = if (source.kind == TelemetryKind.OTLP_PUSH) newViewToken(source) else null
        return TelemetrySourceSaved(sources.save(source).toDto(), token)
    }

    @Transactional
    fun update(id: Long, req: TelemetrySourceSaveRequest): TelemetrySourceSaved {
        val source = find(id)
        apply(source, req)
        val token = if (source.kind == TelemetryKind.OTLP_PUSH && source.viewTokenHash == null) newViewToken(source) else null
        if (source.kind != TelemetryKind.OTLP_PUSH) source.viewTokenHash = null
        if (!source.kind.pulled) source.monitorCredential = null
        if (source.monitored) startMonitor(source)
        return TelemetrySourceSaved(source.toDto(), token)
    }

    /** Switches background monitoring (ADR-0010); see [MonitoringRequest] for the credential. */
    @Transactional
    fun setMonitoring(id: Long, req: MonitoringRequest): TelemetrySourceDto {
        val source = find(id)
        if (source.kind.pulled) {
            when {
                req.credential == null -> {}
                req.credential.isBlank() -> source.monitorCredential = null
                !AppClient.validToken(req.credential) ->
                    throw IllegalArgumentException("The token contains characters that cannot be sent in a header")
                else -> source.monitorCredential = cipher.encrypt(req.credential.trim())
            }
        }
        source.monitored = req.enabled!!
        if (source.monitored) startMonitor(source) else monitors.stop(id)
        return source.toDto()
    }

    @Transactional(readOnly = true)
    fun monitorStatus(id: Long): MonitorStatusDto {
        val source = find(id)
        val m = monitors.get(id)
        val lines = m?.buffer?.snapshot().orEmpty()
        return MonitorStatusDto(
            source.monitored, m?.alive == true, m?.health, m?.healthAt, m?.errors?.toMap().orEmpty(),
            lines.size, lines.firstOrNull()?.receivedAt, m?.startedAt,
        )
    }

    /**
     * Buffered logs of a monitored source, oldest first, at most [LogQuery.limit] (the newest). Throws
     * [IllegalStateException] when the source is not monitored.
     */
    @Transactional(readOnly = true)
    fun recentLogs(id: Long, query: LogQuery): RecentLogsDto {
        find(id)
        val m = monitors.get(id) ?: throw IllegalStateException("Source $id is not monitored; an admin can enable background monitoring")
        val min = query.minLevel?.uppercase()?.let { LEVELS.indexOf(if (it == "WARNING") "WARN" else it) }?.takeIf { it >= 0 }
        val needle = query.contains?.trim()?.lowercase()?.ifEmpty { null }
        val all = m.buffer.snapshot()
        // In a log file, a line without a level (stack trace, wrapped message) belongs to the line before it.
        val continues = m.kind == TelemetryKind.SPRING_ACTUATOR
        var previous = -1
        val matches = all.filter { b ->
            val level = b.line.level?.let { LEVELS.indexOf(it.uppercase()) } ?: if (continues) previous else -1
            previous = level
            (min == null || level >= min) &&
                (needle == null || b.line.text.lowercase().contains(needle)) &&
                (query.since == null || (b.line.at ?: b.receivedAt) >= query.since)
        }
        val lines = matches.takeLast(query.limit.coerceIn(1, 1000)).map {
            MonitoredLogLine(it.receivedAt, it.line.at, it.line.level, it.line.text, it.line.service, it.line.attributes)
        }
        return RecentLogsDto(id, lines, matches.size, all.size)
    }

    /**
     * Reads the metrics [names] of a pulled source once, with its stored credential (ADR-0014), whether or not it is
     * monitored. Throws [ScrapeException] when the application does not deliver them. Not transactional: a slow
     * application must not hold a database connection.
     */
    fun scrapeMetrics(id: Long, names: Set<String>): List<MetricSample> {
        val source = find(id)
        require(source.kind.pulled) { "Only Actuator and Prometheus sources have metrics" }
        val credential = try {
            source.monitorCredential?.let(cipher::decrypt)
        } catch (e: Exception) {
            throw ScrapeException(ScrapeProblem.CREDENTIAL_UNREADABLE, "The stored token cannot be decrypted")
        }
        val base = source.baseUrl.orEmpty()
        val url = if (source.kind == TelemetryKind.SPRING_ACTUATOR) "$base/actuator/prometheus" else base
        // Causes are not attached: the JDK puts a rejected header value, the token, into its message.
        val body = try {
            val (status, body, _) = AppClient(AppClient.authorization(credential)).request(url, null, MAX_METRICS_BYTES + 1)
            if (status !in 200..299) throw AppHttpException(status)
            body
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            throw ScrapeException(problemOf(e), scrapeError(e))
        }
        if (body.size > MAX_METRICS_BYTES) throw ScrapeException(ScrapeProblem.TOO_LARGE, "Metrics are larger than 8 MB")
        val samples = PrometheusText.parse(body.decodeToString(), Int.MAX_VALUE, names).samples
        if (samples.isEmpty()) throw ScrapeException(ScrapeProblem.NO_METRICS, "None of the measured metrics found")
        return samples
    }

    private fun problemOf(e: Exception) = when {
        e is AppHttpException && e.status in setOf(401, 403) -> ScrapeProblem.UNAUTHORIZED
        e is AppHttpException && e.status == 404 -> ScrapeProblem.NOT_FOUND
        e is AppHttpException -> ScrapeProblem.HTTP_ERROR
        e is HttpTimeoutException -> ScrapeProblem.TIMEOUT
        e is IllegalArgumentException -> ScrapeProblem.INVALID_ADDRESS
        else -> ScrapeProblem.UNREACHABLE
    }

    /** Starts the monitors of monitored sources when the application is up. */
    @EventListener(ApplicationReadyEvent::class)
    @Transactional(readOnly = true)
    fun startMonitors() {
        val monitored = sources.findAllByOrderByNameAsc().filter { it.monitored }
        monitored.forEach(::startMonitor)
        if (monitored.isNotEmpty()) log.info("Monitoring {} telemetry source(s) in the background", monitored.size)
    }

    private fun startMonitor(source: TelemetrySource) {
        val credential = source.monitorCredential?.let { runCatching { cipher.decrypt(it) }.getOrNull() }
        monitors.start(source, credential)
    }

    /** Issues a new viewer token for an OTLP source; the old one stops working. */
    @Transactional
    fun renewViewToken(id: Long): TelemetrySourceSaved {
        val source = find(id)
        require(source.kind == TelemetryKind.OTLP_PUSH) { "Only OTLP sources have a viewer token" }
        return TelemetrySourceSaved(source.toDto(), newViewToken(source))
    }

    @Transactional
    fun saveDashboard(id: Long, dashboard: String?) {
        find(id).dashboard = dashboard?.ifBlank { null }
    }

    @Transactional
    fun delete(id: Long) {
        sources.delete(find(id))
        monitors.stop(id)
    }

    /** The database deletes a project's sources with it; their monitors stop once that is committed. */
    @EventListener
    fun onProjectDeleting(e: ProjectDeletingEvent) {
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = monitors.stopProject(e.projectId)
        })
    }

    /** Opens a live session for [user]; for OTLP sources [token] must be the viewer token. */
    @Transactional(readOnly = true)
    fun openSession(user: String, sourceId: Long, token: String?): String {
        val source = find(sourceId)
        if (source.kind == TelemetryKind.OTLP_PUSH) {
            val expected = source.viewTokenHash ?: throw ViewTokenException()
            if (!MessageDigest.isEqual(hash(token.orEmpty().trim()).toByteArray(), expected.toByteArray())) throw ViewTokenException()
        }
        return live.open(user, source, token)
    }

    /**
     * OTLP records pushed by an application of [projectId]: kept by monitored sources (ADR-0010) and sent to live
     * viewers; false when nobody watches live.
     */
    fun ingest(projectId: Long, lines: List<OtlpLogLine>): Boolean {
        monitors.ingestOtlp(projectId, lines)
        return live.publishOtlp(projectId, lines)
    }

    private fun apply(source: TelemetrySource, req: TelemetrySourceSaveRequest) {
        val name = req.name!!.trim()
        require(name.isNotEmpty()) { "Name is required" }
        requireNotNull(projects.get(req.projectId!!)) { "Project not found" }
        val kind = req.kind!!
        val url = req.baseUrl?.trim()?.trimEnd('/')?.ifEmpty { null }
        if (kind.pulled) {
            requireNotNull(url) { "URL is required" }
            val uri = runCatching { URI.create(url) }.getOrNull()
            require(uri != null && uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) { "URL must be http(s)" }
        }
        source.projectId = req.projectId
        source.name = name
        source.kind = kind
        source.baseUrl = if (kind.pulled) url else null
        source.serviceName = if (kind == TelemetryKind.OTLP_PUSH) req.serviceName?.trim()?.ifEmpty { null } else null
        source.scrapeIntervalSeconds = req.scrapeIntervalSeconds ?: 5
    }

    private fun newViewToken(source: TelemetrySource): String {
        val token = "hdv_" + HexFormat.of().formatHex(ByteArray(24).also(random::nextBytes))
        source.viewTokenHash = hash(token)
        return token
    }

    private fun hash(token: String) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))

    private fun find(id: Long) = sources.findById(id).orElseThrow { NoSuchElementException("Telemetry source not found") }

    private companion object {
        const val MAX_METRICS_BYTES = 8 * 1024 * 1024
        val LEVELS = listOf("TRACE", "DEBUG", "INFO", "WARN", "ERROR", "FATAL")
    }
}
