package com.nominori.helpdesk.telemetry.live

import com.nominori.helpdesk.telemetry.dto.LogLine
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.model.TelemetrySource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.util.unit.DataSize
import tools.jackson.databind.json.JsonMapper
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/** A log line kept by a monitor, with the time the backend received it. */
data class BufferedLine(val seq: Long, val receivedAt: Long, val line: LogLine)

/**
 * The most recent log lines of one application: at most [capacity] lines and about [maxBytes] of text, none older
 * than [maxAgeMs]. In memory only; a restart starts empty (ADR-0010).
 */
class LogBuffer(private val capacity: Int, private val maxAgeMs: Long, private val maxBytes: Long) {
    private val lines = ArrayDeque<BufferedLine>()
    private var seq = 0L
    private var bytes = 0L

    @Synchronized
    fun add(batch: List<LogLine>, now: Long = System.currentTimeMillis()) {
        for (l in batch) {
            lines.addLast(BufferedLine(++seq, now, l))
            bytes += size(l)
            while (lines.size > capacity || (bytes > maxBytes && lines.isNotEmpty())) removeFirst()
        }
        prune(now)
    }

    @Synchronized
    fun snapshot(now: Long = System.currentTimeMillis()): List<BufferedLine> {
        prune(now)
        return lines.toList()
    }

    private fun prune(now: Long) {
        while (lines.isNotEmpty() && now - lines.first().receivedAt > maxAgeMs) removeFirst()
    }

    private fun removeFirst() {
        bytes -= size(lines.removeFirst().line)
    }

    /** Upper estimate of the heap a line holds: two bytes per character plus object overhead. */
    private fun size(l: LogLine): Long {
        val attributes = l.attributes?.entries?.sumOf { (k, v) -> 2L * (k.length + v.length) + 100 } ?: 0L
        return 2L * (l.text.length + (l.level?.length ?: 0) + (l.service?.length ?: 0)) + attributes + 100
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
    client: AppClient?,
    val buffer: LogBuffer,
    private val json: JsonMapper,
    private val logIntervalMs: Long,
    private val healthIntervalMs: Long,
    private val logRetryIntervalMs: Long,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    val startedAt = System.currentTimeMillis()

    @Volatile var health: String? = null
        private set
    @Volatile var healthAt: Long? = null
        private set
    val errors = ConcurrentHashMap<String, String>()

    @Volatile private var client = client
    @Volatile private var nextLogs = 0L
    @Volatile private var nextHealth = 0L
    @Volatile private var running = true
    private var thread: Thread? = null
    private val tail: LogTail? = client?.takeIf { kind == TelemetryKind.SPRING_ACTUATOR }?.let { LogTail(it, "$baseUrl/actuator/logfile") }

    fun start() {
        if (client != null) thread = Thread.ofVirtual().name("telemetry-monitor-$sourceId").start(::run)
    }

    /** Whether this monitor watches exactly what [source] now describes, so it can go on with its buffer. */
    fun watches(source: TelemetrySource) = source.projectId == projectId && source.kind == kind &&
        source.serviceName == serviceName && monitoredUrl(source) == baseUrl

    /** Uses [newClient] (the credential may have changed) from now on and checks again at once. */
    fun refresh(newClient: AppClient?) {
        client = newClient
        if (newClient != null) tail?.client = newClient
        nextLogs = 0L
        nextHealth = 0L
    }

    fun stop() {
        running = false
        thread?.interrupt()
    }

    val alive: Boolean get() = running && (client == null || thread?.isAlive == true)

    private fun run() {
        while (running) {
            val now = System.currentTimeMillis()
            if (tail != null && now >= nextLogs) {
                nextLogs = now + logIntervalMs
                part("logs") {
                    try {
                        val lines = tail.poll()
                        if (lines.isNotEmpty()) buffer.add(lines)
                    } catch (e: AppHttpException) {
                        // no log file exposed, or not yet (startup, redeployment): ask less often
                        if (e.status == 404) nextLogs = now + logRetryIntervalMs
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
            val message = scrapeError(e)
            if (errors.put(name, message) != message) log.info("Monitor of telemetry source {}: {} failed: {}", sourceId, name, message)
            if (name == "health") {
                health = "UNREACHABLE"
                healthAt = System.currentTimeMillis()
            }
        }
    }
}

private fun monitoredUrl(source: TelemetrySource) = source.baseUrl?.trimEnd('/').orEmpty()

/** The running monitors, one per monitored telemetry source (ADR-0010). */
@Component
class AppMonitors(
    private val json: JsonMapper,
    @Value("\${helpdesk.telemetry.monitor.buffer-lines:5000}") private val bufferLines: Int,
    @Value("\${helpdesk.telemetry.monitor.buffer-size:16MB}") private val bufferSize: DataSize,
    @Value("\${helpdesk.telemetry.monitor.retention:24h}") private val retention: Duration,
    @Value("\${helpdesk.telemetry.monitor.log-interval:5s}") private val logInterval: Duration,
    @Value("\${helpdesk.telemetry.monitor.health-interval:30s}") private val healthInterval: Duration,
    @Value("\${helpdesk.telemetry.monitor.log-retry-interval:1m}") private val logRetryInterval: Duration,
) : DisposableBean {
    private val monitors = ConcurrentHashMap<Long, AppMonitor>()

    /**
     * Starts monitoring [source]; [authorization] is the decrypted credential of pulled sources. A running monitor
     * of the same application goes on with the new credential. When the source now points elsewhere (another
     * project, URL, kind or service) a new monitor starts with an empty buffer, so logs never change projects.
     */
    fun start(source: TelemetrySource, authorization: String?) {
        val client = if (source.kind.pulled) AppClient(AppClient.authorization(authorization)) else null
        monitors.compute(source.id!!) { id, current ->
            if (current != null && current.alive && current.watches(source)) {
                current.refresh(client)
                return@compute current
            }
            current?.stop()
            AppMonitor(
                id, source.projectId, source.kind, source.serviceName, monitoredUrl(source), client,
                LogBuffer(bufferLines, retention.toMillis(), bufferSize.toBytes()),
                json, logInterval.toMillis(), healthInterval.toMillis(), logRetryInterval.toMillis(),
            ).also { it.start() }
        }
    }

    /** Stops the monitors of every source of [projectId]. */
    fun stopProject(projectId: Long) {
        monitors.values.filter { it.projectId == projectId }.forEach { stop(it.sourceId) }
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
