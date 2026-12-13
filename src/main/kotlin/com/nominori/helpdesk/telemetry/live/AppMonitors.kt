package com.nominori.helpdesk.telemetry.live

import com.nominori.helpdesk.telemetry.dto.LogLine
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.model.TelemetrySource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/** A log line kept by a monitor, with the time the backend received it. */
data class BufferedLine(val seq: Long, val receivedAt: Long, val line: LogLine)

/**
 * The most recent log lines of one application: at most [capacity] lines, none older than [maxAgeMs]. In memory
 * only; a restart starts empty (ADR-0010).
 */
class LogBuffer(private val capacity: Int, private val maxAgeMs: Long) {
    private val lines = ArrayDeque<BufferedLine>()
    private var seq = 0L

    @Synchronized
    fun add(batch: List<LogLine>, now: Long = System.currentTimeMillis()) {
        for (l in batch) {
            lines.addLast(BufferedLine(++seq, now, l))
            if (lines.size > capacity) lines.removeFirst()
        }
        prune(now)
    }

    @Synchronized
    fun snapshot(now: Long = System.currentTimeMillis()): List<BufferedLine> {
        prune(now)
        return lines.toList()
    }

    private fun prune(now: Long) {
        while (lines.isNotEmpty() && now - lines.first().receivedAt > maxAgeMs) lines.removeFirst()
    }
}

/**
 * Background monitor of one application (ADR-0010). Pulled sources get their own virtual thread that tails the log
 * file and checks health whether or not anybody watches; OTLP sources are fed by [AppMonitors.ingestOtlp]. This is
 * the place where per-application analysis (automatic reports) will hook in.
 */
class AppMonitor(
    val sourceId: Long,
    val projectId: Long,
    val kind: TelemetryKind,
    val serviceName: String?,
    private val baseUrl: String,
    private val client: AppClient?,
    val buffer: LogBuffer,
    private val json: JsonMapper,
    private val logIntervalMs: Long,
    private val healthIntervalMs: Long,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    val startedAt = System.currentTimeMillis()

    @Volatile var health: String? = null
        private set
    @Volatile var healthAt: Long? = null
        private set
    val errors = ConcurrentHashMap<String, String>()

    @Volatile private var running = true
    private var thread: Thread? = null
    private var tail: LogTail? = client?.takeIf { kind == TelemetryKind.SPRING_ACTUATOR }?.let { LogTail(it, "$baseUrl/actuator/logfile") }

    fun start() {
        if (client != null) thread = Thread.ofVirtual().name("telemetry-monitor-$sourceId").start(::run)
    }

    fun stop() {
        running = false
        thread?.interrupt()
    }

    val alive: Boolean get() = running && (client == null || thread?.isAlive == true)

    private fun run() {
        var nextLogs = 0L
        var nextHealth = 0L
        while (running) {
            val now = System.currentTimeMillis()
            if (tail != null && now >= nextLogs) {
                nextLogs = now + logIntervalMs
                part("logs") {
                    try {
                        val lines = tail!!.poll()
                        if (lines.isNotEmpty()) buffer.add(lines)
                    } catch (e: AppHttpException) {
                        if (e.status == 404) tail = null // no log file exposed: stop asking
                        throw e
                    }
                }
            }
            if (now >= nextHealth) {
                nextHealth = now + healthIntervalMs
                part("health") { checkHealth(now) }
            }
            try {
                Thread.sleep(1_000)
            } catch (e: InterruptedException) {
                return
            }
        }
    }

    private fun checkHealth(now: Long) {
        val c = client ?: return
        val status = if (kind == TelemetryKind.SPRING_ACTUATOR) {
            runCatching { json.readTree(c.get("$baseUrl/actuator/health", 64 * 1024)).path("status").asString("UNKNOWN") }
                .getOrElse { e -> if (e is AppHttpException && e.status == 503) "DOWN" else throw e }
        } else {
            c.get(baseUrl, 8 * 1024 * 1024)
            "UP" // the metrics endpoint answers
        }
        health = status
        healthAt = now
    }

    private fun part(name: String, block: () -> Unit) {
        try {
            block()
            errors.remove(name)
        } catch (e: InterruptedException) {
            running = false
        } catch (e: Exception) {
            val message = when (e) {
                is AppHttpException -> e.message!!
                is java.net.http.HttpTimeoutException -> "Timed out"
                is java.net.ConnectException -> "Connection refused"
                else -> "${e.javaClass.simpleName}: ${e.message?.take(200)}"
            }
            if (errors.put(name, message) != message) log.info("Monitor of telemetry source {}: {} failed: {}", sourceId, name, message)
            if (name == "health") {
                health = "UNREACHABLE"
                healthAt = System.currentTimeMillis()
            }
        }
    }
}

/** The running monitors, one per monitored telemetry source (ADR-0010). */
@Component
class AppMonitors(
    private val json: JsonMapper,
    @Value("\${helpdesk.telemetry.monitor.buffer-lines:5000}") private val bufferLines: Int,
    @Value("\${helpdesk.telemetry.monitor.retention:24h}") private val retention: Duration,
    @Value("\${helpdesk.telemetry.monitor.log-interval:5s}") private val logInterval: Duration,
    @Value("\${helpdesk.telemetry.monitor.health-interval:30s}") private val healthInterval: Duration,
) : DisposableBean {
    private val monitors = ConcurrentHashMap<Long, AppMonitor>()

    /** (Re)starts the monitor of [source]; [authorization] is the decrypted credential of pulled sources. Keeps buffered lines. */
    fun start(source: TelemetrySource, authorization: String?) {
        val id = source.id!!
        val previous = monitors.remove(id)
        previous?.stop()
        val buffer = previous?.buffer ?: LogBuffer(bufferLines, retention.toMillis())
        val client = if (source.kind.pulled) AppClient(AppClient.authorization(authorization)) else null
        val monitor = AppMonitor(
            id, source.projectId, source.kind, source.serviceName, source.baseUrl?.trimEnd('/').orEmpty(), client, buffer,
            json, logInterval.toMillis(), healthInterval.toMillis(),
        )
        monitors[id] = monitor
        monitor.start()
    }

    fun stop(sourceId: Long) {
        monitors.remove(sourceId)?.stop()
    }

    fun get(sourceId: Long): AppMonitor? = monitors[sourceId]

    fun count() = monitors.size

    /** Keeps OTLP records of [projectId] for its monitored OTLP sources. */
    fun ingestOtlp(projectId: Long, lines: List<OtlpLogLine>) {
        for (m in monitors.values) {
            if (m.kind != TelemetryKind.OTLP_PUSH || m.projectId != projectId) continue
            val mine = lines.filter { m.serviceName == null || m.serviceName.equals(it.service, ignoreCase = true) }
            if (mine.isNotEmpty()) m.buffer.add(mine.map { it.line })
        }
    }

    override fun destroy() {
        monitors.values.forEach { it.stop() }
        monitors.clear()
    }
}
