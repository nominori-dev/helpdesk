package com.nominori.helpdesk.performance

import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.telemetry.dto.MonitoringRequest
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaveRequest
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.service.TelemetryService
import com.nominori.helpdesk.web.InternalApi
import com.nominori.helpdesk.web.InternalApiTestClient
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val API = "${InternalApi.PREFIX}/performance"
private const val TOKEN = "prometheus-test-token"

/** ADR-0014 with a stubbed Prometheus; the queries themselves are checked against a real one by hand. */
@SpringBootTest
@AutoConfigureMockMvc
class PerformanceApiTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val telemetry: TelemetryService,
    @Autowired val users: UserService,
) {
    private val json = JsonMapper()
    private val client = InternalApiTestClient(mvc)
    private val appToken = "app-secret-token"
    @Volatile private var appStatus = 200
    @Volatile private var stall = false

    private val app = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newVirtualThreadPerTaskExecutor()
        createContext("/actuator/prometheus") { ex ->
            val status = if (ex.requestHeaders.getFirst("Authorization") != "Bearer $appToken") 401 else appStatus
            val body = "process_cpu_usage 0.25\nsecret_metric 1\n".toByteArray()
            if (stall) {
                ex.sendResponseHeaders(200, 1_000)
                ex.responseBody.apply { write(body); flush() }
                Thread.sleep(20_000)
            }
            ex.sendResponseHeaders(status, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        start()
    }

    @AfterEach
    fun stop() = app.stop(0)

    private fun source(kind: TelemetryKind = TelemetryKind.SPRING_ACTUATOR, credential: String? = appToken): Long {
        val project = projects.create("perf-" + UUID.randomUUID().toString().take(8)).project
        val id = telemetry.create(TelemetrySourceSaveRequest(project.id, "app", kind, "http://127.0.0.1:${app.address.port}")).source.id
        if (credential != null) telemetry.setMonitoring(id, MonitoringRequest(false, credential))
        return id
    }

    private fun send(auth: InternalApiTestClient.Auth, method: String, path: String, body: Any? = null): Pair<Int, JsonNode> {
        val req = when (method) { "GET" -> get(path); "PUT" -> put(path); "POST" -> post(path); else -> delete(path) }
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))
        val res = client.perform(auth, req).andReturn().response
        return res.status to json.readTree(res.contentAsString.ifEmpty { "{}" })
    }

    private fun measuring(auth: InternalApiTestClient.Auth, id: Long, on: Boolean = true) = send(auth, "PUT", "$API/sources/$id", mapOf("enabled" to on))

    private fun figures(id: Long) = mvc.perform(get("/prometheus/targets/$id").header("Authorization", "Bearer $TOKEN")).andReturn().response

    private fun reported(auth: InternalApiTestClient.Auth, id: Long) =
        send(auth, "GET", "$API/sources").second.toList().first { it.path("sourceId").asLong() == id }

    @Test
    fun `prometheus reads a measured source with the stored token, which nobody sees`() {
        val auth = client.login()
        val id = source()
        assertEquals(404, figures(id).status, "not measured yet")
        assertEquals(200, measuring(auth, id).first)

        val targets = mvc.perform(get("/prometheus/targets").header("Authorization", "Bearer $TOKEN").with { it.serverName = "backend"; it.serverPort = 8081; it })
            .andExpect(status().isOk).andReturn().response.contentAsString
        val target = json.readTree(targets).toList().first { it.path("labels").path("source").asString() == "$id" }
        assertEquals("backend:8081", target.path("targets").path(0).asString())
        assertEquals("/prometheus/targets/$id", target.path("labels").path("__metrics_path__").asString())

        val body = figures(id).contentAsString
        assertTrue("helpdesk_app_up 1\n" in body && "helpdesk_app_cpu_ratio 0.25\n" in body, body)
        assertFalse("secret_metric" in body || appToken in body || appToken in targets)
        val dto = reported(auth, id)
        assertTrue(dto.path("lastSuccessAt").asLong() > 0 && dto.path("problem").isNull, dto.toString())
        assertFalse(appToken in dto.toString())

        measuring(auth, id, on = false)
        assertEquals(404, figures(id).status)
    }

    @Test
    fun `downtime is counted, a missing token only reported`() {
        val auth = client.login()
        val id = source()
        measuring(auth, id)
        appStatus = 503
        assertEquals("helpdesk_app_up 0\n", figures(id).contentAsString)
        assertEquals("HTTP_ERROR", reported(auth, id).path("problem").asString())

        val open = source(credential = null)
        measuring(auth, open)
        assertEquals("", figures(open).contentAsString)
        assertEquals("UNAUTHORIZED", reported(auth, open).path("problem").asString())
    }

    @Test
    fun `an application that stalls in the middle of an answer is given up`() {
        val auth = client.login()
        val id = source()
        measuring(auth, id)
        stall = true
        val start = System.nanoTime()
        assertEquals("helpdesk_app_up 0\n", figures(id).contentAsString)
        assertTrue((System.nanoTime() - start) / 1e9 < 12, "answers within Prometheus' scrape timeout")
        assertEquals("TIMEOUT", reported(auth, id).path("problem").asString())
    }

    @Test
    fun `only prometheus' token opens its paths`() {
        val id = source()
        measuring(client.login(), id)
        for (path in listOf("/prometheus/targets", "/prometheus/targets/$id")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized)
            mvc.perform(get(path).header("Authorization", "Bearer wrong")).andExpect(status().isUnauthorized)
            client.perform(client.login(), get(path)).andExpect(status().isUnauthorized)
        }
    }

    @Test
    fun `everything is for admins only`() {
        val name = "u-" + UUID.randomUUID().toString().take(8)
        users.create(name, "a-long-password-1", Role.USER)
        val user = client.login(name, "a-long-password-1")
        val id = source()
        val report = mapOf("sourceId" to id, "title" to "x", "from" to 0, "to" to 1)
        for ((method, path, body) in listOf(
            Triple("GET", "$API/status", null), Triple("GET", "$API/sources", null),
            Triple("PUT", "$API/sources/$id", mapOf("enabled" to true)), Triple("GET", "$API/sources/$id/measurements?from=0&to=1", null),
            Triple("GET", "$API/reports", null), Triple("POST", "$API/reports", report),
            Triple("GET", "$API/reports/1", null), Triple("DELETE", "$API/reports/1", null),
        )) assertEquals(403, send(user, method, path, body).first, "$method $path")
        mvc.perform(get("$API/sources")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `a report is saved without figures, reopened and deleted`() {
        val auth = client.login()
        val id = source()
        val now = System.currentTimeMillis()
        val period = mapOf("sourceId" to id, "title" to " Load test ", "from" to now - 3_600_000, "to" to now)
        val (created, report) = send(auth, "POST", "$API/reports", period)
        assertEquals(201, created, report.toString())
        val reportId = report.path("info").path("id").asLong()
        val (_, opened) = send(auth, "GET", "$API/reports/$reportId")
        assertEquals("Load test", opened.path("info").path("title").asString())
        val summary = opened.path("data").path("summary")
        assertEquals(60, summary.path("measuredMinutes").asInt())
        assertEquals(3600, summary.path("requests").asInt())
        assertEquals(1.0, summary.path("requestRate").asDouble())
        assertEquals(0.01, summary.path("errorRate").asDouble())
        assertTrue(summary.path("latencyP95").isNull, "NaN from Prometheus is no value")
        assertEquals(60, opened.path("data").path("points").size())

        assertTrue(send(auth, "GET", "$API/reports").second.toList().any { it.path("id").asLong() == reportId })
        assertEquals(204, send(auth, "DELETE", "$API/reports/$reportId").first)
        assertEquals(404, send(auth, "GET", "$API/reports/$reportId").first)
    }

    @Test
    fun `explains what cannot be done`() {
        val auth = client.login()
        val now = System.currentTimeMillis()
        assertEquals(400, measuring(auth, source(TelemetryKind.OTLP_PUSH, credential = null)).first)
        assertEquals(404, measuring(auth, 999_999).first)
        val id = source()
        val path = "$API/sources/$id/measurements"
        assertEquals(400, send(auth, "GET", "$path?from=${now - 8L * 86_400_000}&to=$now").first, "longer than 7 days")
        assertEquals(400, send(auth, "GET", "$path?from=$now&to=${now + 60_000}").first, "no finished minute")
        prometheusStatus = 500
        try {
            assertEquals(503, send(auth, "GET", "$path?from=${now - 3_600_000}&to=$now").first)
        } finally {
            prometheusStatus = 200
        }
        measured = 0
        try {
            assertEquals(409, send(auth, "POST", "$API/reports", mapOf("sourceId" to id, "title" to "x", "from" to now - 3_600_000, "to" to now)).first)
        } finally {
            measured = 60
        }
    }

    companion object {
        @Volatile private var prometheusStatus = 200
        @Volatile private var measured = 60

        /** Answers every instant query with the same few figures. */
        private val prometheus = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/v1/") { ex ->
                val form = URLDecoder.decode(ex.requestBody.readAllBytes().decodeToString(), Charsets.UTF_8)
                fun figure(name: String, value: String) = """{"metric":{"figure":"$name"},"value":[1,"$value"]}"""
                val result = if ("\"requestSeconds\"" !in form) "" else
                    listOf(figure("seconds", "${measured * 60}"), figure("requests", "3600"), figure("serverErrors", "36"), figure("p95", "NaN")).joinToString(",")
                val body = """{"status":"success","data":{"result":[$result]}}""".toByteArray()
                ex.sendResponseHeaders(prometheusStatus, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            start()
        }

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("helpdesk.performance.prometheus-url") { "http://127.0.0.1:${prometheus.address.port}" }
            registry.add("helpdesk.performance.prometheus-token") { TOKEN }
        }

        @JvmStatic
        @AfterAll
        fun stopPrometheus() = prometheus.stop(0)
    }
}

/** The default installation: no Prometheus. */
@SpringBootTest
@AutoConfigureMockMvc
class PerformanceDisabledTests(@Autowired val mvc: MockMvc, @Autowired val projects: ProjectService, @Autowired val telemetry: TelemetryService) {
    private val client = InternalApiTestClient(mvc)

    @Test
    fun `without prometheus the feature is off and says so`() {
        val auth = client.login()
        val body = client.perform(auth, get("$API/status")).andExpect(status().isOk).andReturn().response.contentAsString
        assertEquals("""{"enabled":false,"prometheusReady":false}""", body)
        client.perform(auth, get("$API/sources")).andExpect(status().isOk)
        client.perform(auth, get("$API/reports")).andExpect(status().isOk)
        val project = projects.create("off-" + UUID.randomUUID().toString().take(8)).project
        val id = telemetry.create(TelemetrySourceSaveRequest(project.id, "app", TelemetryKind.SPRING_ACTUATOR, "http://127.0.0.1:1")).source.id
        client.perform(auth, put("$API/sources/$id").contentType(MediaType.APPLICATION_JSON).content("""{"enabled":true}""")).andExpect(status().isConflict)
        // An empty configured token must not let anybody in.
        mvc.perform(get("/prometheus/targets").header("Authorization", "Bearer ")).andExpect(status().isNotFound)
    }
}
