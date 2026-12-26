package com.nominori.helpdesk.plugin

import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.plugin.client.PluginClient
import com.nominori.helpdesk.plugin.repository.PluginRepository
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportSource
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApi
import com.nominori.helpdesk.web.InternalApiTestClient
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ADR-0013: a plugin is reviewed and installed, adds a connection type, an action and UI, and uses the plugin API. */
@SpringBootTest
@AutoConfigureMockMvc
class PluginEndToEndTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val reports: ReportService,
    @Autowired val pipeline: PipelineService,
    @Autowired val connections: ConnectionService,
    @Autowired val users: UserService,
    @Autowired val rows: PluginRepository,
) {
    private class Call(val path: String, val body: String, val timestamp: String?, val signature: String?)

    private val json = JsonMapper()
    private val client = InternalApiTestClient(mvc)
    private val admin by lazy { client.login() }
    private val key = "p" + UUID.randomUUID().toString().take(8)
    private val calls = CopyOnWriteArrayList<Call>()

    private var version = "1.0"
    private var steps = """[{"key":"create","label":"Create ticket","connection":"account","fields":[{"name":"title","label":"Title"}]}]"""
    private var answers: Map<String, Pair<Int, String>> = mapOf()

    private fun manifest() = """{"apiVersion":1,"key":"$key","name":"Tickets $key","version":"$version",
        "permissions":["projects:read","reports:read"],"events":["report.created","report.status_changed"],
        "connections":[{"key":"account","label":"Ticket account","fields":[{"name":"url","label":"URL"},{"name":"token","label":"Token","secret":true}]}],
        "steps":$steps,
        "ui":[{"key":"ticket","slot":"report.sidebar","title":"Ticket"},{"key":"setup","slot":"page","title":"Setup","adminOnly":true},
              {"key":"stats","slot":"project.tab","title":"Stats"}]}"""

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val path = ex.requestURI.path.removePrefix("/plugin")
            val body = ex.requestBody.readBytes().decodeToString()
            calls += Call(path, body, ex.requestHeaders.getFirst("X-Helpdesk-Timestamp"), ex.requestHeaders.getFirst("X-Helpdesk-Signature"))
            val (status, answer) = answers[path] ?: when (path) {
                "/manifest" -> 200 to manifest()
                "/connections/account/test" -> 200 to """{"success":true,"message":"Hello"}"""
                "/steps/create" -> 200 to """{"success":true,"message":"Created T-1","url":"https://tickets.example.com/T-1"}"""
                "/events" -> 204 to ""
                else -> 200 to """{"view":{"type":"Text","text":"ok"},"toast":{"message":"Saved"}}"""
            }
            val bytes = answer.toByteArray()
            ex.sendResponseHeaders(status, if (status == 204) -1 else bytes.size.toLong())
            ex.responseBody.use { if (status != 204) it.write(bytes) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}/plugin"

    @AfterEach
    fun cleanUp() {
        server.stop(0)
        // events of other tests must not be sent to this one's plugin
        rows.findByKey(key)?.let { it.enabled = false; rows.save(it) }
    }

    private fun internal(method: HttpMethod, path: String, body: Any? = null, auth: InternalApiTestClient.Auth = admin): MockHttpServletResponse =
        client.perform(auth, request(method, InternalApi.PREFIX + path).apply { body?.let { contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(it)) } })
            .andReturn().response

    private fun api(token: String?, method: HttpMethod, path: String, body: Any? = null): MockHttpServletResponse = mvc.perform(
        request(method, "/api/plugin/v1$path").apply {
            token?.let { header("Authorization", "Bearer $it") }
            body?.let { contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(it)) }
        }
    ).andReturn().response

    private fun MockHttpServletResponse.json(status: Int = 200): JsonNode {
        assertEquals(status, this.status, contentAsString)
        return json.readTree(contentAsString)
    }

    private fun install(projectIds: List<Long>? = null): JsonNode {
        val preview = internal(HttpMethod.POST, "/plugins/preview", mapOf("url" to "$url/")).json()
        assertEquals(url, preview.path("baseUrl").asString())
        return internal(HttpMethod.POST, "/plugins", mapOf("url" to url, "digest" to preview.path("digest").asString(), "projectIds" to projectIds)).json(201)
    }

    private fun project() = projects.create("plugin-" + UUID.randomUUID().toString().take(8)).project.id

    private fun report(projectId: Long, pipeline: Boolean = false) =
        reports.createManual(CreateIssueRequest(projectId, "Crash of bob@example.com", "It fails", runPipeline = pipeline)).id

    private fun <T : Any> await(probe: () -> T?): T {
        repeat(200) {
            probe()?.let { return it }
            Thread.sleep(50)
        }
        error("Nothing happened")
    }

    private fun setupStep(projectId: Long): Pair<Long, Long> {
        val connection = internal(
            HttpMethod.POST, "/connections",
            mapOf("name" to "acc-$key", "type" to "PLUGIN", "pluginType" to "$key/account", "values" to mapOf("url" to "https://t.example.com", "token" to "s3cret")),
        ).json(201)
        assertEquals("https://t.example.com", connection.path("summary").asString())
        assertEquals("", connection.path("values").path("token").asString())
        val connectionId = connection.path("id").asLong()
        val step = internal(
            HttpMethod.POST, "/projects/$projectId/steps",
            mapOf("type" to "PLUGIN", "pluginType" to "$key/create", "connectionId" to connectionId, "values" to mapOf("title" to "Bug: {{report.title}}"), "enabled" to true, "stopOnFailure" to false),
        ).json(201)
        assertEquals("Create ticket", step.path("typeLabel").asString())
        return connectionId to step.path("id").asLong()
    }

    @Test
    fun `nothing is installed when the plugin changed after the review`() {
        val preview = internal(HttpMethod.POST, "/plugins/preview", mapOf("url" to url)).json()
        version = "2.0"
        val res = internal(HttpMethod.POST, "/plugins", mapOf("url" to url, "digest" to preview.path("digest").asString()))
        assertEquals(409, res.status)
        assertNull(rows.findByKey(key))
    }

    @Test
    fun `bad addresses and manifests are explained`() {
        for (bad in listOf("ftp://x", "nonsense", "http://user:pw@host", "$url?x=1")) {
            assertEquals(400, internal(HttpMethod.POST, "/plugins/preview", mapOf("url" to bad)).status, bad)
        }
        answers = mapOf("/manifest" to (302 to ""))
        assertContains(internal(HttpMethod.POST, "/plugins/preview", mapOf("url" to url)).json(400).path("detail").asString(), "HTTP 302")
        answers = mapOf("/manifest" to (200 to "x".repeat(60_000)))
        assertContains(internal(HttpMethod.POST, "/plugins/preview", mapOf("url" to url)).json(400).path("detail").asString(), "larger than 48 KB")
    }

    @Test
    fun `only admins manage plugins`() {
        val name = "u-$key"
        users.create(name, "test-password-123", Role.USER)
        val user = client.login(name, "test-password-123")
        assertEquals(403, internal(HttpMethod.GET, "/plugins", auth = user).status)
        assertEquals(403, internal(HttpMethod.POST, "/plugins/preview", mapOf("url" to url), user).status)
    }

    @Test
    fun `a pipeline runs the plugin's action with its connection`() {
        val secret = install().path("signingSecret").asString()
        val types = internal(HttpMethod.GET, "/connection-types").json().values().filter { it.path("pluginType").asString("") == "$key/account" }
        assertEquals("Tickets $key", types.single().path("pluginName").asString())

        val projectId = project()
        val (connectionId, stepId) = setupStep(projectId)
        val test = internal(HttpMethod.POST, "/connections/test", mapOf("id" to connectionId, "type" to "PLUGIN", "pluginType" to "$key/account", "values" to mapOf("url" to "u"))).json()
        assertTrue(test.path("success").asBoolean(), test.toString())
        assertEquals("s3cret", json.readTree(calls.last { it.path == "/connections/account/test" }.body).path("values").path("token").asString())

        val reportId = report(projectId, pipeline = true)
        val execution = await { pipeline.executions(reportId).singleOrNull() }
        assertEquals("Create ticket", execution.stepLabel)
        assertEquals("https://tickets.example.com/T-1", execution.resultUrl)

        val call = calls.single { it.path == "/steps/create" }
        assertEquals("v1=" + PluginClient.sign(secret, call.timestamp!!, call.path, call.body), call.signature)
        val body = json.readTree(call.body)
        assertEquals("report-$reportId-step-$stepId", body.path("idempotencyKey").asString())
        assertEquals(reportId, body.path("report").path("id").asLong())
        assertFalse("bob@example.com" in call.body, "report text is anonymised")
        assertTrue(body.path("config").path("title").asString().startsWith("Bug: Crash of"))
        assertEquals("s3cret", body.path("connection").path("token").asString())
    }

    @Test
    fun `a failing action fails the step and is shown to the admin until it works again`() {
        install()
        val projectId = project()
        setupStep(projectId)
        answers = mapOf("/steps/create" to (400 to "no such queue"))
        val reportId = report(projectId, pipeline = true)
        await { reports.detail(reportId)!!.status.takeIf { it == ReportStatus.FAILED } }
        assertContains(pipeline.executions(reportId).single().message!!, "HTTP 400: no such queue")
        assertContains(assertNotNull(rows.findByKey(key)!!.lastError), "/steps/create")
        // the events of the report may fail or clear it independently, so wait for the outcome of a good run
        answers = mapOf()
        pipeline.rerun(reportId)
        await { reports.detail(reportId)!!.status.takeIf { it == ReportStatus.DONE } }
        await { rows.findByKey(key)!!.takeIf { it.lastError == null } }
    }

    @Test
    fun `types in use protect the plugin from being removed`() {
        install()
        val projectId = project()
        val (connectionId, stepId) = setupStep(projectId)
        assertContains(internal(HttpMethod.DELETE, "/plugins/$key").json(409).path("detail").asString(), "$key/account, $key/create")

        steps = "[]"
        version = "2.0"
        fun update(): MockHttpServletResponse {
            val digest = internal(HttpMethod.POST, "/plugins/preview", mapOf("url" to url)).json().path("digest").asString()
            return internal(HttpMethod.PUT, "/plugins/$key", mapOf("url" to url, "digest" to digest))
        }
        assertContains(update().json(409).path("detail").asString(), "$key/create")
        pipeline.delete(stepId)
        assertEquals("2.0", update().json().path("manifest").path("version").asString())
        connections.delete(connectionId)
        assertEquals(204, internal(HttpMethod.DELETE, "/plugins/$key").status)
    }

    @Test
    fun `views are checked, and only admins learn why one failed`() {
        install()
        val name = "u-$key"
        users.create(name, "test-password-123", Role.USER)
        val user = client.login(name, "test-password-123")
        fun mine(auth: InternalApiTestClient.Auth) = internal(HttpMethod.GET, "/plugin-ui", auth = auth).json().values()
            .filter { it.path("plugin").asString() == key }.map { it.path("key").asString() }
        assertEquals(listOf("ticket", "setup", "stats"), mine(admin))
        assertEquals(listOf("ticket"), mine(user))
        assertEquals(404, internal(HttpMethod.POST, "/plugin-ui/$key/setup", emptyMap<String, Any>(), user).status)

        val reportId = report(project())
        val ask = mapOf("reportId" to reportId, "action" to "link", "values" to mapOf("id" to "T-9"), "language" to "de")
        val view = internal(HttpMethod.POST, "/plugin-ui/$key/ticket", ask, user).json()
        assertEquals("ok", view.path("view").path("text").asString())
        assertEquals("SUCCESS", view.path("toast").path("tone").asString())
        val sent = json.readTree(calls.last { it.path == "/ui/ticket" }.body)
        assertEquals("T-9", sent.path("action").path("values").path("id").asString())
        assertEquals(name, sent.path("user").path("username").asString())
        assertEquals(reportId, sent.path("report").path("id").asLong())

        answers = mapOf("/ui/ticket" to (200 to """{"view":{"type":"Script","src":"x"}}"""))
        assertContains(internal(HttpMethod.POST, "/plugin-ui/$key/ticket", ask).json(502).path("detail").asString(), "unknown type 'Script'")
        assertEquals("The plugin did not respond", internal(HttpMethod.POST, "/plugin-ui/$key/ticket", ask, user).json(502).path("detail").asString())

        internal(HttpMethod.PUT, "/plugins/$key/settings", mapOf("enabled" to false)).json()
        assertEquals(emptyList(), mine(admin))
        assertEquals(404, internal(HttpMethod.POST, "/plugin-ui/$key/ticket", ask).status)
    }

    @Test
    fun `the plugin API gives approved permissions in allowed projects only`() {
        val allowed = project()
        val other = project()
        val token = install(listOf(allowed)).path("token").asString()
        val visible = report(allowed)
        val hidden = report(other)

        assertEquals(401, api(null, HttpMethod.GET, "/me").status)
        assertEquals(401, api("hdx_wrong", HttpMethod.GET, "/me").status)
        assertEquals(key, api(token, HttpMethod.GET, "/me").json().path("key").asString())
        assertEquals(listOf(allowed), api(token, HttpMethod.GET, "/projects").json().values().map { it.path("id").asLong() })
        assertEquals(listOf(visible), api(token, HttpMethod.GET, "/reports").json().path("items").values().map { it.path("id").asLong() })
        assertEquals(0, api(token, HttpMethod.GET, "/reports?projectId=$other").json().path("total").asInt())
        assertFalse("bob@example.com" in api(token, HttpMethod.GET, "/reports/$visible").also { it.json() }.contentAsString)
        assertEquals(404, api(token, HttpMethod.GET, "/reports/$hidden").status)
        // not approved: reports:write
        assertEquals(403, api(token, HttpMethod.POST, "/reports", mapOf("projectId" to allowed, "title" to "x")).status)
        assertEquals(403, api(token, HttpMethod.PATCH, "/reports/$visible/workflow", mapOf("status" to "CLOSED")).status)
        // the token opens nothing else
        assertEquals(401, mvc.perform(request(HttpMethod.GET, "${InternalApi.PREFIX}/projects").header("Authorization", "Bearer $token")).andReturn().response.status)
        assertEquals(404, internal(HttpMethod.POST, "/plugin-ui/$key/ticket", mapOf("reportId" to hidden)).status)

        val fresh = internal(HttpMethod.POST, "/plugins/$key/credentials").json().path("token").asString()
        assertEquals(401, api(token, HttpMethod.GET, "/me").status)
        assertEquals(200, api(fresh, HttpMethod.GET, "/me").status)
        internal(HttpMethod.PUT, "/plugins/$key/settings", mapOf("enabled" to false)).json()
        assertEquals(401, api(fresh, HttpMethod.GET, "/me").status)
    }

    @Test
    fun `an approved plugin creates and moves reports`() {
        val allowed = project()
        val other = project()
        val token = install(listOf(allowed)).path("token").asString()
        rows.findByKey(key)!!.let { it.manifest = it.manifest.replace("\"reports:read\"", "\"reports:read\",\"reports:write\""); rows.save(it) }
        assertEquals(404, api(token, HttpMethod.POST, "/reports", mapOf("projectId" to other, "title" to "x")).status)
        val id = api(token, HttpMethod.POST, "/reports", mapOf("projectId" to allowed, "title" to "From a plugin")).json(201).path("id").asLong()
        assertEquals(204, api(token, HttpMethod.PATCH, "/reports/$id/workflow", mapOf("status" to "RESOLVED")).status)
        val report = reports.detail(id)!!
        assertEquals(ReportSource.PLUGIN, report.source)
        assertEquals("Tickets $key", report.createdByAgent)
        assertEquals(WorkflowStatus.RESOLVED, report.workflowStatus)
    }

    @Test
    fun `events reach subscribers for allowed projects`() {
        val allowed = project()
        install(listOf(allowed))
        val hidden = report(project())
        val id = report(allowed)
        reports.moveToWorkflow(id, WorkflowStatus.CLOSED)
        val events = await { calls.filter { it.path == "/events" }.map { json.readTree(it.body) }.takeIf { it.size >= 2 } }
        val moved = events.single { it.path("type").asString() == "report.status_changed" }
        assertEquals(id, moved.path("reportId").asLong())
        assertEquals("CLOSED", moved.path("to").asString())
        assertEquals(id, events.single { it.path("type").asString() == "report.created" }.path("reportId").asLong())
        assertFalse(events.any { it.path("reportId").asLong() == hidden })
    }
}
