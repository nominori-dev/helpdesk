package com.nominori.helpdesk.telemetry.live

import com.nominori.helpdesk.telemetry.dto.LogLine
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.model.TelemetrySource
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.springframework.util.unit.DataSize
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppMonitorsTest {
    @Volatile private var logStatus = 206
    private val logRequests = AtomicInteger()
    private val log = "INFO one\nERROR two\n".toByteArray()

    private val app = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/actuator/logfile") { ex ->
            logRequests.incrementAndGet()
            val fresh = ex.requestHeaders.getFirst("Range").startsWith("bytes=-")
            val status = if (logStatus == 206 && !fresh) 416 else logStatus
            if (status == 206) ex.responseHeaders.add("Content-Range", "bytes 0-${log.size - 1}/${log.size}")
            ex.sendResponseHeaders(status, if (status == 206) log.size.toLong() else -1)
            if (status == 206) ex.responseBody.write(log)
            ex.close()
        }
        createContext("/actuator/health") { ex ->
            val body = """{"status":"UP"}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.write(body); ex.close()
        }
        start()
    }
    private val interval = Duration.ofMillis(100)
    private val monitors = AppMonitors(JsonMapper(), 100, DataSize.ofMegabytes(1), Duration.ofHours(1), interval, interval, interval)

    @AfterEach
    fun stop() {
        monitors.destroy()
        app.stop(0)
    }

    private fun source(projectId: Long = 1, url: String = "http://127.0.0.1:${app.address.port}") =
        TelemetrySource(projectId, "app", TelemetryKind.SPRING_ACTUATOR, id = 7).apply { baseUrl = url }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            assertTrue(System.currentTimeMillis() < deadline, "timed out: $what")
            Thread.sleep(20)
        }
    }

    private fun lines() = monitors.get(7)!!.buffer.snapshot().map { it.line.text }

    @Test
    fun `saving a source again keeps its lines once`() {
        monitors.start(source(), "a")
        await("first lines") { lines().size == 2 }
        val before = monitors.get(7)
        monitors.start(source(), "b")
        assertSame(before, monitors.get(7))
        val seen = logRequests.get()
        await("another poll") { logRequests.get() >= seen + 2 }
        assertEquals(listOf("INFO one", "ERROR two"), lines())
    }

    @Test
    fun `a source moved to another project starts with an empty buffer`() {
        monitors.start(source(), null)
        await("first lines") { lines().size == 2 }
        val old = monitors.get(7)!!
        logStatus = 404
        monitors.start(source(projectId = 2), null)
        assertNotSame(old, monitors.get(7))
        assertFalse(old.alive)
        assertEquals(emptyList(), lines())
    }

    @Test
    fun `log collection resumes after a 404`() {
        logStatus = 404
        monitors.start(source(), null)
        await("404 reported") { monitors.get(7)!!.errors["logs"] == "HTTP 404" }
        logStatus = 206
        await("lines") { lines().size == 2 }
    }

    @Test
    fun `errors never contain the token`() {
        monitors.start(source(), "secret\u200Btoken")
        await("both parts failed") { monitors.get(7)!!.errors.size == 2 }
        assertFalse(monitors.get(7)!!.errors.values.any { "secret" in it }, monitors.get(7)!!.errors.toString())
        assertFalse(AppClient.validToken("secret\u200Btoken"))
        assertTrue(AppClient.validToken(" Basic dXNlcjpwdw== "))
    }

    @Test
    fun `concurrent starts leave one stoppable monitor`() {
        val barrier = CyclicBarrier(8)
        val started = java.util.concurrent.ConcurrentHashMap.newKeySet<AppMonitor>()
        (1..8).map { p ->
            thread { barrier.await(); monitors.start(source(projectId = p.toLong()), null); monitors.get(7)?.let(started::add) }
        }.forEach { it.join() }
        assertEquals(1, started.count { it.alive })
        monitors.stop(7)
        assertEquals(0, started.count { it.alive })
        val seen = Thread.sleep(300).let { logRequests.get() }
        Thread.sleep(1_500)
        assertEquals(seen, logRequests.get(), "nobody polls any more")
    }

    @Test
    fun `buffer is limited by size, counting attributes`() {
        val buffer = LogBuffer(1_000, 60_000, maxBytes = 100_000)
        repeat(50) { buffer.add(listOf(LogLine(null, "INFO", "line $it", attributes = mapOf("a" to "x".repeat(10_000))))) }
        val kept = buffer.snapshot().map { it.line.text }
        assertEquals(listOf("line 46", "line 47", "line 48", "line 49"), kept)
        buffer.add(listOf(LogLine(null, null, "y".repeat(100_000))))
        assertEquals(0, buffer.snapshot().size)
        buffer.add(listOf(LogLine(null, null, "small")))
        assertEquals(1, buffer.snapshot().size)
    }
}
