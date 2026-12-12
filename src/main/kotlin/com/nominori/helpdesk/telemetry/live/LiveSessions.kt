package com.nominori.helpdesk.telemetry.live

import com.nominori.helpdesk.telemetry.dto.HealthEvent
import com.nominori.helpdesk.telemetry.dto.LogsEvent
import com.nominori.helpdesk.telemetry.dto.MetricsEvent
import com.nominori.helpdesk.telemetry.dto.ScrapeErrorEvent
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.model.TelemetrySource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import tools.jackson.databind.json.JsonMapper
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class TooManySessionsException : RuntimeException("Too many live telemetry sessions; close one first")

/**
 * Live telemetry sessions (ADR-0008). Everything lives in memory and only while a viewer is connected: a session is
 * opened with the source's token, attached to one Server-Sent Events stream, and dropped (token included) when that
 * stream ends. Nothing is written to the database or the log.
 *
 * Pulled sources are scraped on virtual threads while attached. OTLP push sources receive records from
 * [publishOtlp], which drops everything when nobody watches the project.
 */
@Component
class LiveSessions(
    private val json: JsonMapper,
    @Value("\${helpdesk.telemetry.session-timeout:30m}") private val timeout: Duration,
    @Value("\${helpdesk.telemetry.max-sessions-per-user:5}") private val maxPerUser: Int,
    @Value("\${helpdesk.telemetry.max-sessions:50}") private val maxTotal: Int,
) : DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)

    private class Session(
        val id: String,
        val user: String,
        val sourceId: Long,
        val kind: TelemetryKind,
        val projectId: Long,
        val serviceName: String?,
        val baseUrl: String,
        val intervalMs: Long,
        val client: AppClient?,
        val createdAt: Long = System.currentTimeMillis(),
    ) {
        @Volatile var emitter: SseEmitter? = null
        val busy = AtomicBoolean(false)
        var nextMetrics = 0L
        var nextLogs = 0L
        var nextHealth = 0L
        var tail: LogTail? = client?.takeIf { kind == TelemetryKind.SPRING_ACTUATOR }?.let { LogTail(it, "$baseUrl/actuator/logfile") }
        val lastError = ConcurrentHashMap<String, String>()
    }

    private val sessions = ConcurrentHashMap<String, Session>()
    private val ticker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "telemetry-ticker").apply { isDaemon = true } }
    private val workers = Executors.newVirtualThreadPerTaskExecutor()
    private val delivery = ThreadPoolExecutor(
        1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(1000),
        { r -> Thread(r, "telemetry-otlp").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardPolicy(),
    )

    init {
        ticker.scheduleWithFixedDelay({ runCatching { tick() }.onFailure { log.warn("Telemetry tick failed", it) } }, 1, 1, TimeUnit.SECONDS)
    }

    /** Opens a session for [user]; it must be attached within a minute. */
    fun open(user: String, source: TelemetrySource, token: String?): String {
        if (sessions.size >= maxTotal || sessions.values.count { it.user == user } >= maxPerUser) throw TooManySessionsException()
        val base = source.baseUrl?.trim()?.trimEnd('/').orEmpty()
        val client = if (source.kind.pulled) AppClient(AppClient.authorization(token)) else null
        val s = Session(
            UUID.randomUUID().toString(), user, source.id!!, source.kind, source.projectId, source.serviceName, base,
            source.scrapeIntervalSeconds.coerceIn(2, 300) * 1000L, client,
        )
        sessions[s.id] = s
        return s.id
    }

    /** The event stream of session [id]; null when it does not exist, belongs to someone else or is attached. */
    fun attach(id: String, user: String): SseEmitter? {
        val s = sessions[id]?.takeIf { it.user == user && it.emitter == null } ?: return null
        val emitter = SseEmitter(timeout.toMillis())
        emitter.onCompletion { close(id) }
        emitter.onError { close(id) }
        emitter.onTimeout { close(id); emitter.complete() }
        s.emitter = emitter
        emitter.send(SseEmitter.event().comment("connected"))
        return emitter
    }

    fun close(id: String) {
        sessions.remove(id)
    }

    /** Number of open sessions (for monitoring and tests). */
    fun count() = sessions.size

    /** Hands OTLP log records of project [projectId] to its live viewers; false when nobody watches. */
    fun publishOtlp(projectId: Long, lines: List<OtlpLogLine>): Boolean {
        val viewers = sessions.values.filter { it.kind == TelemetryKind.OTLP_PUSH && it.projectId == projectId && it.emitter != null }
        if (viewers.isEmpty()) return false
        delivery.execute {
            for (v in viewers) {
                val mine = lines.filter { v.serviceName == null || v.serviceName.equals(it.service, ignoreCase = true) }
                if (mine.isNotEmpty()) send(v, "logs", LogsEvent(mine.map { it.line }))
            }
        }
        return true
    }

    private fun tick() {
        val now = System.currentTimeMillis()
        for (s in sessions.values) {
            if (s.emitter == null) {
                if (now - s.createdAt > 60_000) close(s.id) // opened but never attached
                continue
            }
            if (s.client == null || !s.busy.compareAndSet(false, true)) continue
            workers.execute {
                try {
                    scrape(s, System.currentTimeMillis())
                } finally {
                    s.busy.set(false)
                }
            }
        }
    }

    private fun scrape(s: Session, now: Long) {
        val client = s.client ?: return
        if (now >= s.nextMetrics) {
            s.nextMetrics = now + s.intervalMs
            part(s, "metrics") {
                val url = if (s.kind == TelemetryKind.SPRING_ACTUATOR) "${s.baseUrl}/actuator/prometheus" else s.baseUrl
                val parsed = PrometheusText.parse(client.get(url, MAX_METRICS_BYTES))
                send(s, "metrics", MetricsEvent(now, parsed.types, parsed.samples))
            }
        }
        if (s.tail != null && now >= s.nextLogs) {
            s.nextLogs = now + LOG_INTERVAL_MS
            part(s, "logs") {
                try {
                    val lines = s.tail!!.poll()
                    if (lines.isNotEmpty()) send(s, "logs", LogsEvent(lines))
                } catch (e: AppHttpException) {
                    if (e.status == 404) s.tail = null // no log file exposed: stop asking
                    throw e
                }
            }
        }
        if (s.kind == TelemetryKind.SPRING_ACTUATOR && now >= s.nextHealth) {
            s.nextHealth = now + maxOf(s.intervalMs, HEALTH_INTERVAL_MS)
            part(s, "health") {
                val status = runCatching { json.readTree(client.get("${s.baseUrl}/actuator/health", 64 * 1024)).path("status").asString("UNKNOWN") }
                    .getOrElse { e -> if (e is AppHttpException && e.status == 503) "DOWN" else throw e }
                send(s, "health", HealthEvent(now, status))
            }
        }
    }

    /** Runs one scrape part; reports a failure once until it changes or the part recovers. */
    private fun part(s: Session, name: String, block: () -> Unit) {
        try {
            block()
            if (s.lastError.remove(name) != null) send(s, "recovered", mapOf("part" to name))
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (e: Exception) {
            val message = when (e) {
                is AppHttpException -> e.message!!
                is java.net.http.HttpTimeoutException -> "Timed out"
                is java.net.ConnectException -> "Connection refused"
                else -> "${e.javaClass.simpleName}: ${e.message?.take(200)}"
            }
            if (s.lastError.put(name, message) != message) send(s, "scrape-error", ScrapeErrorEvent(name, message))
        }
    }

    private fun send(s: Session, event: String, data: Any) {
        val emitter = s.emitter ?: return
        try {
            synchronized(emitter) { emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON)) }
        } catch (e: Exception) {
            close(s.id)
            runCatching { emitter.completeWithError(e) }
        }
    }

    override fun destroy() {
        ticker.shutdownNow()
        workers.shutdownNow()
        delivery.shutdownNow()
        sessions.values.forEach { s -> s.emitter?.let { runCatching { it.complete() } } }
        sessions.clear()
    }

    private companion object {
        const val MAX_METRICS_BYTES = 8 * 1024 * 1024
        const val LOG_INTERVAL_MS = 2_000L
        const val HEALTH_INTERVAL_MS = 10_000L
    }
}
