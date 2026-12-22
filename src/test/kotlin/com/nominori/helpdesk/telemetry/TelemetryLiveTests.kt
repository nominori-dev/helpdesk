package com.nominori.helpdesk.telemetry

import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.telemetry.dto.LogQuery
import com.nominori.helpdesk.telemetry.dto.MonitoringRequest
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaveRequest
import com.nominori.helpdesk.telemetry.live.AppMonitors
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.service.TelemetryService
import com.nominori.helpdesk.web.InternalApi
import com.nominori.helpdesk.web.InternalApiTestClient
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ADR-0008: live sessions scrape or receive telemetry only while attached, and never echo tokens. */
@SpringBootTest
@AutoConfigureMockMvc
class TelemetryLiveTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val telemetry: TelemetryService,
    @Autowired val monitors: AppMonitors,
) {
    private val json = JsonMapper()
    private val client = InternalApiTestClient(mvc)
    @Volatile private var logFile = "2026-12-12 INFO app started\n"
    private val appToken = "app-secret-token"

    /** A Spring Boot application's Actuator that requires `Bearer app-secret-token`. */
    private val app = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/actuator/") { ex ->
            if (ex.requestHeaders.getFirst("Authorization") != "Bearer $appToken") {
                ex.sendResponseHeaders(401, -1); ex.close(); return@createContext
            }
            val (status, body) = when (ex.requestURI.path) {
                "/actuator/prometheus" -> 200 to "# TYPE jvm_threads_live_threads gauge\njvm_threads_live_threads 42.0\n"
                "/actuator/health" -> 200 to """{"status":"UP"}"""
                "/actuator/logfile" -> {
                    val bytes = logFile
                    ex.responseHeaders.add("Content-Range", "bytes 0-${bytes.length - 1}/${bytes.length}")
                    206 to bytes
                }
                else -> 404 to ""
            }
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }

    @AfterEach
    fun stop() = app.stop(0)

    private fun createSource(auth: InternalApiTestClient.Auth, projectId: Long, kind: String, url: String? = null) =
        json.readTree(
            client.perform(
                auth,
                post("${InternalApi.PREFIX}/telemetry/sources").contentType(MediaType.APPLICATION_JSON).content(
                    json.writeValueAsString(mapOf("projectId" to projectId, "name" to "src-$kind", "kind" to kind, "baseUrl" to url, "scrapeIntervalSeconds" to 2))
                ),
            ).andExpect(status().isCreated).andReturn().response.contentAsString
        )

    private fun openSession(auth: InternalApiTestClient.Auth, sourceId: Long, token: String?) = client.perform(
        auth,
        post("${InternalApi.PREFIX}/telemetry/sessions").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(mapOf("sourceId" to sourceId, "token" to token))),
    )

    private fun attach(auth: InternalApiTestClient.Auth, sessionId: String): MvcResult = client.perform(
        auth, get("${InternalApi.PREFIX}/telemetry/sessions/$sessionId/events").accept(MediaType.TEXT_EVENT_STREAM),
    ).andExpect(status().isOk).andReturn()

    private fun awaitBody(result: MvcResult, vararg wanted: String): String {
        var body = ""
        repeat(150) {
            body = result.response.contentAsString
            if (wanted.all { body.contains(it) }) return body
            Thread.sleep(50)
        }
        return body
    }

    @Test
    fun `actuator source streams metrics, logs and health without the token`() {
        val auth = client.login()
        val project = projects.create("tel-" + UUID.randomUUID().toString().take(8)).project
        val source = createSource(auth, project.id, "SPRING_ACTUATOR", "http://127.0.0.1:${app.address.port}/")
        val session = json.readTree(
            openSession(auth, source.path("source").path("id").asLong(), appToken).andExpect(status().isCreated)
                .andReturn().response.contentAsString
        ).path("id").asString()

        val stream = attach(auth, session)
        val body = awaitBody(stream, "\"value\":42.0", "app started", "\"status\":\"UP\"")
        assertTrue(body.contains("\"name\":\"jvm_threads_live_threads\"") && body.contains("\"value\":42.0"), body)
        assertTrue(body.contains("app started"), body)
        assertTrue(body.contains("\"status\":\"UP\""), body)
        assertFalse(body.contains(appToken), body)

        // A session attaches once; someone else's session id is not found either.
        client.perform(auth, get("${InternalApi.PREFIX}/telemetry/sessions/$session/events")).andExpect(status().isNotFound)
    }

    @Test
    fun `a wrong application token is reported as a scrape error`() {
        val auth = client.login()
        val project = projects.create("tel-" + UUID.randomUUID().toString().take(8)).project
        val source = createSource(auth, project.id, "SPRING_ACTUATOR", "http://127.0.0.1:${app.address.port}")
        val session = json.readTree(
            openSession(auth, source.path("source").path("id").asLong(), "nope").andReturn().response.contentAsString
        ).path("id").asString()
        val body = awaitBody(attach(auth, session), "event:scrape-error", "HTTP 401")
        assertTrue(body.contains("\"part\":\"metrics\""), body)
    }

    @Test
    fun `otlp logs reach viewers holding the viewer token and are dropped otherwise`() {
        val auth = client.login()
        val issued = projects.create("otlp-" + UUID.randomUUID().toString().take(8))
        val created = createSource(auth, issued.project.id, "OTLP_PUSH")
        val sourceId = created.path("source").path("id").asLong()
        val viewToken = created.path("viewToken").asString()
        assertTrue(viewToken.startsWith("hdv_"))

        val payload = """{"resourceLogs":[{"scopeLogs":[{"logRecords":[{"severityText":"ERROR","body":{"stringValue":"checkout exploded"}}]}]}]}"""
        fun push() = mvc.perform(
            post("/api/v1/otlp/v1/logs").contentType(MediaType.APPLICATION_JSON).header("X-Api-Key", issued.apiKey).content(payload)
        ).andExpect(status().isOk)

        push() // nobody watching: accepted and dropped
        openSession(auth, sourceId, "hdv_wrong").andExpect(status().isForbidden)
        val session = json.readTree(openSession(auth, sourceId, viewToken).andExpect(status().isCreated).andReturn().response.contentAsString).path("id").asString()
        val stream = attach(auth, session)
        push()
        val body = awaitBody(stream, "checkout exploded")
        assertTrue(body.contains("event:logs") && body.contains("\"level\":\"ERROR\""), body)
        assertFalse(body.contains(viewToken), body)
    }

    @Test
    fun `otlp export needs the project api key`() {
        mvc.perform(post("/api/v1/otlp/v1/logs").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun `monitored sources are watched in the background with a stored credential`() {
        val auth = client.login()
        val project = projects.create("monitor-${UUID.randomUUID().toString().take(8)}").project
        val id = createSource(auth, project.id, "SPRING_ACTUATOR", "http://127.0.0.1:${app.address.port}").path("source").path("id").asLong()
        val saved = client.perform(
            auth,
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("${InternalApi.PREFIX}/telemetry/sources/$id/monitoring")
                .contentType(MediaType.APPLICATION_JSON).content("""{"enabled":true,"credential":"$appToken"}"""),
        ).andExpect(status().isOk).andReturn().response.contentAsString
        assertFalse(saved.contains(appToken), "the credential is never returned")
        assertTrue(json.readTree(saved).path("hasMonitorCredential").asBoolean())

        var status = json.createObjectNode() as tools.jackson.databind.JsonNode
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            status = json.readTree(client.perform(auth, get("${InternalApi.PREFIX}/telemetry/sources/$id/monitor")).andReturn().response.contentAsString)
            if (status.path("health").asString("") == "UP" && status.path("bufferedLines").asInt() > 0) break
            Thread.sleep(200)
        }
        assertTrue(status.path("running").asBoolean(), status.toString())
        assertTrue(status.path("health").asString("") == "UP", status.toString())
        assertTrue(status.path("bufferedLines").asInt() == 1, status.toString())

        client.perform(
            auth,
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("${InternalApi.PREFIX}/telemetry/sources/$id/monitoring")
                .contentType(MediaType.APPLICATION_JSON).content("""{"enabled":false}"""),
        ).andExpect(status().isOk)
        val off = json.readTree(client.perform(auth, get("${InternalApi.PREFIX}/telemetry/sources/$id/monitor")).andReturn().response.contentAsString)
        assertFalse(off.path("running").asBoolean())
    }

    @Test
    fun `level filter keeps stack traces and deleting the project stops its monitors`() {
        logFile = "INFO fine\nERROR Unhandled exception\njava.lang.NullPointerException\n\tat com.shop.Cart.total(Cart.kt:7)\nINFO next\n"
        val project = projects.create("trace-" + UUID.randomUUID().toString().take(8)).project
        val id = telemetry.create(
            TelemetrySourceSaveRequest(project.id, "app", TelemetryKind.SPRING_ACTUATOR, "http://127.0.0.1:${app.address.port}"),
        ).source.id
        assertFailsWith<IllegalArgumentException> { telemetry.setMonitoring(id, MonitoringRequest(true, "bad\u200Btoken")) }
        telemetry.setMonitoring(id, MonitoringRequest(true, appToken))
        val deadline = System.currentTimeMillis() + 10_000
        while (monitors.get(id)!!.buffer.snapshot().size < 5 && System.currentTimeMillis() < deadline) Thread.sleep(50)
        assertEquals(
            listOf("ERROR Unhandled exception", "java.lang.NullPointerException", "\tat com.shop.Cart.total(Cart.kt:7)"),
            telemetry.recentLogs(id, LogQuery(minLevel = "WARN")).lines.map { it.text },
        )

        val monitor = monitors.get(id)!!
        projects.delete(project.id)
        assertNull(monitors.get(id))
        assertFalse(monitor.alive)
    }
}
