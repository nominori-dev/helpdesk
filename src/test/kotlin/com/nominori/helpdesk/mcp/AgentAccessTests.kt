package com.nominori.helpdesk.mcp

import com.nominori.helpdesk.mcp.dto.AgentScope
import com.nominori.helpdesk.mcp.model.OAuthClient
import com.nominori.helpdesk.mcp.repository.AccessTokenRepository
import com.nominori.helpdesk.mcp.repository.OAuthClientRepository
import com.nominori.helpdesk.mcp.service.AccessTokenService
import com.nominori.helpdesk.mcp.service.AuthorizeOutcome
import com.nominori.helpdesk.mcp.service.OAuthService
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportSource
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.telemetry.dto.MonitoringRequest
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaveRequest
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.service.TelemetryService
import com.nominori.helpdesk.web.InternalApi
import com.nominori.helpdesk.web.InternalApiTestClient
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ADR-0011: MCP endpoint, personal tokens, the browser sign-in (OAuth with PKCE) and scope/project limits. */
@SpringBootTest
@AutoConfigureMockMvc
class AgentAccessTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val reports: ReportService,
    @Autowired val users: UserService,
    @Autowired val telemetry: TelemetryService,
    @Autowired val oauth: OAuthService,
    @Autowired val access: AccessTokenService,
    @Autowired val clientRows: OAuthClientRepository,
    @Autowired val tokenRows: AccessTokenRepository,
    @Autowired val tx: TransactionTemplate,
) {
    private val json = JsonMapper()
    private val client = InternalApiTestClient(mvc)
    private fun unique() = UUID.randomUUID().toString().take(8)

    private fun JsonNode.list(): List<JsonNode> = (0 until size()).map { get(it) }

    private fun mcp(token: String?, body: Map<String, Any?>): MockHttpServletResponse = mvc.perform(
        post("/mcp").contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
            .content(json.writeValueAsString(body)).apply { if (token != null) header("Authorization", "Bearer $token") },
    ).andReturn().response

    private fun rpc(token: String, method: String, params: Map<String, Any?> = emptyMap()): JsonNode {
        val res = mcp(token, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to method, "params" to params))
        assertEquals(200, res.status, res.contentAsString)
        return json.readTree(res.contentAsString)
    }

    private fun call(token: String, tool: String, args: Map<String, Any?> = emptyMap()) =
        rpc(token, "tools/call", mapOf("name" to tool, "arguments" to args)).path("result")

    /** The single text block of a tool result; results are sent once, never also as structuredContent. */
    private fun text(result: JsonNode): String {
        assertTrue(result.path("structuredContent").isMissingNode, "results are sent once")
        return result.path("content").get(0).path("text").asString()
    }

    private fun data(result: JsonNode) = json.readTree(text(result))

    private fun personalToken(auth: InternalApiTestClient.Auth, scopes: List<String>, projectIds: List<Long>? = null): String {
        val res = client.perform(
            auth,
            post("${InternalApi.PREFIX}/agent-access/tokens").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(mapOf("name" to "test", "scopes" to scopes, "projectIds" to projectIds))),
        ).andReturn().response
        assertEquals(201, res.status, res.contentAsString)
        return json.readTree(res.contentAsString).path("token").asString()
    }

    @Test
    fun `without a token the endpoint points to its sign-in metadata`() {
        val res = mcp(null, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "initialize"))
        assertEquals(401, res.status)
        assertContains(res.getHeader("WWW-Authenticate")!!, "resource_metadata=\"http://localhost/.well-known/oauth-protected-resource/mcp\"")
        assertEquals(401, mcp("hdp_wrong", mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")).status)

        val prm = json.readTree(mvc.perform(get("/.well-known/oauth-protected-resource/mcp")).andReturn().response.contentAsString)
        assertEquals("http://localhost/mcp", prm.path("resource").asString())
        val asm = json.readTree(mvc.perform(get("/.well-known/oauth-authorization-server")).andReturn().response.contentAsString)
        assertEquals("http://localhost/oauth/token", asm.path("token_endpoint").asString())
        assertEquals("S256", asm.path("code_challenge_methods_supported").get(0).asString())
    }

    @Test
    fun `an agent designs a layout for its user`() {
        val user = "designer-${unique()}"
        users.create(user, "test-password-123", Role.USER)
        val auth = client.login(user, "test-password-123")
        val token = personalToken(auth, listOf("layouts:write"))
        assertEquals("DEFAULT", data(call(token, "list_layouts")).path("active").asString())

        val saved = data(call(token, "save_layout", mapOf("name" to "Board first", "baseId" to "SIDEBAR", "spec" to mapOf("shell" to mapOf("startPage" to "BOARD")))))
        val id = saved.path("id").asString()
        assertFalse(saved.path("active").asBoolean(), "not switched unless asked")
        assertEquals("SIDE", saved.path("spec").path("shell").path("nav").asString())

        call(token, "save_layout", mapOf("id" to id, "apply" to true, "spec" to mapOf("pages" to mapOf("hidden" to listOf("TELEMETRY")))))
        val list = json.readTree(client.perform(auth, get("${InternalApi.PREFIX}/layouts")).andReturn().response.contentAsString)
        assertEquals(id, list.path("active").asString())
        val mine = list.path("layouts").first { it.path("id").asString() == id }
        assertEquals("test ($user)", mine.path("agent").asString())
        assertEquals("Board first", mine.path("name").asString())
        assertEquals("BOARD", mine.path("spec").path("shell").path("startPage").asString(), "a change keeps the rest")

        val rejected = call(token, "save_layout", mapOf("name" to "x", "spec" to mapOf("shell" to mapOf("onload" to "alert(1)"))))
        assertTrue(rejected.path("isError").asBoolean())
        assertContains(text(rejected), "unknown fields: onload")
        assertTrue(call(token, "save_layout", mapOf("id" to "DEFAULT", "spec" to emptyMap<String, Any>())).path("isError").asBoolean())
        assertEquals("DEFAULT", data(call(token, "apply_layout", mapOf("id" to "DEFAULT"))).path("active").asString())

        val reader = personalToken(auth, listOf("reports:read"))
        assertTrue(rpc(reader, "tools/call", mapOf("name" to "list_layouts")).has("error"), "needs layouts:write")
    }

    @Test
    fun `personal token is limited to its scopes and projects`() {
        val tag = unique()
        val mine = projects.create("mcp-mine-$tag").project
        val other = projects.create("mcp-other-$tag").project
        val visible = reports.createManual(CreateIssueRequest(mine.id, "Checkout crashes $tag")).id
        val hidden = reports.createManual(CreateIssueRequest(other.id, "Secret $tag")).id
        val token = personalToken(client.login(), listOf("reports:read"), listOf(mine.id))

        val init = rpc(token, "initialize", mapOf("protocolVersion" to "2025-06-18", "capabilities" to emptyMap<String, Any>()))
        assertEquals("2025-06-18", init.path("result").path("protocolVersion").asString())
        assertEquals(202, mcp(token, mapOf("jsonrpc" to "2.0", "method" to "notifications/initialized")).status)

        val tools = rpc(token, "tools/list").path("result").path("tools").list().map { it.path("name").asString() }
        assertContains(tools, "search_reports")
        assertFalse("create_report" in tools, "write tools need reports:write")
        assertFalse("get_app_logs" in tools, "log tools need telemetry:read")

        val found = data(call(token, "search_reports", mapOf("query" to tag))).path("reports")
        assertEquals(listOf(visible), found.list().map { it.path("id").asLong() })
        assertTrue(call(token, "get_report", mapOf("id" to hidden)).path("isError").asBoolean())
        assertFalse(call(token, "get_report", mapOf("id" to visible)).path("isError").asBoolean())
        assertEquals(-32602, rpc(token, "tools/call", mapOf("name" to "create_report")).path("error").path("code").asInt())
    }

    @Test
    fun `tokens of a disabled user stop working and revoked tokens too`() {
        val name = "agent-user-${unique()}"
        val user = users.create(name, "agent-password-123", Role.USER)
        val auth = client.login(name, "agent-password-123")
        val token = personalToken(auth, listOf("reports:read", "reports:write"))
        assertEquals(200, mcp(token, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")).status)

        users.update(user.id, Role.USER, false)
        assertEquals(401, mcp(token, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")).status)
        users.update(user.id, Role.USER, true)
        assertEquals(200, mcp(token, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")).status)

        val list = json.readTree(client.perform(auth, get("${InternalApi.PREFIX}/agent-access/tokens")).andReturn().response.contentAsString)
        val id = list.get(0).path("id").asLong()
        assertEquals(204, client.perform(auth, delete("${InternalApi.PREFIX}/agent-access/tokens/$id")).andReturn().response.status)
        assertEquals(401, mcp(token, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")).status)
    }

    @Test
    fun `browser sign-in issues rotating tokens with the approved scopes`() {
        val redirect = "http://127.0.0.1:33418/callback"
        val reg = mvc.perform(
            post("/oauth/register").contentType(MediaType.APPLICATION_JSON).content(
                json.writeValueAsString(mapOf("client_name" to "Claude Code (helpdesk)", "redirect_uris" to listOf(redirect),
                    "grant_types" to listOf("authorization_code", "refresh_token"), "token_endpoint_auth_method" to "none")),
            ),
        ).andReturn().response
        assertEquals(201, reg.status, reg.contentAsString)
        val clientId = json.readTree(reg.contentAsString).path("client_id").asString()
        assertEquals(400, mvc.perform(
            post("/oauth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(mapOf("redirect_uris" to listOf("http://evil.example/cb")))),
        ).andReturn().response.status)

        val verifier = "v".repeat(20) + UUID.randomUUID().toString().replace("-", "")
        // loopback redirects may use another port than registered (RFC 8252)
        val authorize = mvc.perform(
            get("/oauth/authorize").param("response_type", "code").param("client_id", clientId)
                .param("redirect_uri", "http://127.0.0.1:40000/callback").param("state", "xyz")
                .param("scope", "reports:read reports:write telemetry:read")
                .param("code_challenge", OAuthService.s256(verifier)).param("code_challenge_method", "S256")
                .param("resource", "http://localhost/mcp"),
        ).andReturn().response
        assertEquals(302, authorize.status)
        val requestId = URI.create(authorize.redirectedUrl!!).query.substringAfter("request=")
        assertEquals("/authorize", URI.create(authorize.redirectedUrl!!).path)

        val auth = client.login()
        val pending = json.readTree(client.perform(auth, get("${InternalApi.PREFIX}/agent-access/authorizations/$requestId")).andReturn().response.contentAsString)
        assertEquals("Claude Code (helpdesk)", pending.path("clientName").asString())
        assertTrue(pending.path("loopback").asBoolean())

        // the user grants less than asked: read only
        val approved = client.perform(
            auth,
            post("${InternalApi.PREFIX}/agent-access/authorizations/$requestId/approve").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(mapOf("scopes" to listOf("reports:read")))),
        ).andReturn().response
        assertEquals(200, approved.status, approved.contentAsString)
        val back = URI.create(json.readTree(approved.contentAsString).path("redirectUrl").asString())
        assertEquals(40000, back.port)
        assertContains(back.query, "state=xyz")
        val code = back.query.split('&').first { it.startsWith("code=") }.substringAfter("code=")

        fun token(vararg form: Pair<String, String>) = mvc.perform(
            post("/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .apply { form.forEach { (k, v) -> param(k, v) } },
        ).andReturn().response

        assertEquals(400, token("grant_type" to "authorization_code", "client_id" to clientId, "code" to code,
            "code_verifier" to "x".repeat(43)).status, "wrong verifier")
        // the failed attempt used up the code
        assertEquals(400, token("grant_type" to "authorization_code", "client_id" to clientId, "code" to code,
            "code_verifier" to verifier).status)
    }

    @Test
    fun `full sign-in, refresh rotation and reuse detection`() {
        val redirect = "http://localhost:5555/cb"
        val clientId = json.readTree(mvc.perform(
            post("/oauth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(mapOf("client_name" to "agent", "redirect_uris" to listOf(redirect)))),
        ).andReturn().response.contentAsString).path("client_id").asString()
        val verifier = UUID.randomUUID().toString() + UUID.randomUUID().toString()
        val location = mvc.perform(
            get("/oauth/authorize").param("response_type", "code").param("client_id", clientId).param("redirect_uri", redirect)
                .param("code_challenge", OAuthService.s256(verifier)).param("code_challenge_method", "S256"),
        ).andReturn().response.redirectedUrl!!
        val requestId = location.substringAfter("request=")
        val auth = client.login()
        val back = json.readTree(client.perform(
            auth,
            post("${InternalApi.PREFIX}/agent-access/authorizations/$requestId/approve").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(mapOf("scopes" to listOf("reports:read", "telemetry:read")))),
        ).andReturn().response.contentAsString).path("redirectUrl").asString()
        val code = back.substringAfter("code=").substringBefore('&')

        fun token(vararg form: Pair<String, String>): JsonNode {
            val res = mvc.perform(post("/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .apply { form.forEach { (k, v) -> param(k, v) } }).andReturn().response
            return json.readTree(res.contentAsString).also { (it as tools.jackson.databind.node.ObjectNode).put("_status", res.status) }
        }

        val first = token("grant_type" to "authorization_code", "client_id" to clientId, "code" to code,
            "redirect_uri" to redirect, "code_verifier" to verifier)
        assertEquals(200, first.path("_status").asInt(), first.toString())
        assertEquals("reports:read telemetry:read", first.path("scope").asString())
        val access = first.path("access_token").asString()
        assertEquals("helpdesk", rpc(access, "initialize").path("result").path("serverInfo").path("name").asString())

        val second = token("grant_type" to "refresh_token", "client_id" to clientId, "refresh_token" to first.path("refresh_token").asString())
        assertEquals(200, second.path("_status").asInt(), second.toString())
        assertEquals(401, mcp(access, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")).status, "old access token replaced")
        val newAccess = second.path("access_token").asString()
        assertEquals(200, mcp(newAccess, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")).status)

        // replaying the first refresh token revokes the grant
        val replay = token("grant_type" to "refresh_token", "client_id" to clientId, "refresh_token" to first.path("refresh_token").asString())
        assertEquals("invalid_grant", replay.path("error").asString())
        assertEquals(401, mcp(newAccess, mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")).status)
    }

    @Test
    fun `monitored applications keep logs for agents without a viewer`() {
        val project = projects.create("mcp-logs-${unique()}")
        val source = telemetry.create(TelemetrySourceSaveRequest(project.project.id, "orders", TelemetryKind.OTLP_PUSH)).source
        val token = personalToken(client.login(), listOf("telemetry:read"), listOf(project.project.id))
        assertTrue(call(token, "get_app_logs", mapOf("appId" to source.id)).path("isError").asBoolean(), "not monitored yet")

        telemetry.setMonitoring(source.id, MonitoringRequest(enabled = true))
        val otlp = """{"resourceLogs":[{"resource":{"attributes":[{"key":"service.name","value":{"stringValue":"orders"}}]},
            "scopeLogs":[{"logRecords":[
              {"timeUnixNano":"1765600000000000000","severityText":"INFO","body":{"stringValue":"order 1 placed"}},
              {"timeUnixNano":"1765600001000000000","severityText":"ERROR","body":{"stringValue":"payment declined for order 2"}}
            ]}]}]}"""
        val res = mvc.perform(post("/api/v1/otlp/v1/logs").header("X-Api-Key", project.apiKey)
            .contentType(MediaType.APPLICATION_JSON).content(otlp)).andReturn().response
        assertEquals(200, res.status)

        val apps = data(call(token, "list_apps")).path("apps")
        assertEquals(listOf(source.id), apps.list().map { it.path("id").asLong() })
        assertTrue(apps.get(0).path("monitored").asBoolean())
        val logs = text(call(token, "get_app_logs", mapOf("appId" to source.id, "minLevel" to "ERROR"))).lines()
        assertEquals("App ${source.id}: 1 of 2 buffered lines match.", logs[0])
        assertTrue(logs[1].matches(Regex("""\S+Z ERROR payment declined for order 2""")), logs[1])
    }

    @Test
    fun `reports created by agents name the agent and large log results are cut`() {
        val project = projects.create("mcp-agent-${unique()}")
        val token = personalToken(client.login(), listOf("reports:read", "reports:write", "telemetry:read"), listOf(project.project.id))
        val created = data(call(token, "create_report", mapOf("projectId" to project.project.id, "title" to "Timeouts")))
        val report = reports.detail(created.path("id").asLong())!!
        assertEquals(ReportSource.AGENT, report.source)
        assertEquals("test (admin)", report.createdByAgent)
        assertEquals("test (admin)", data(call(token, "get_report", mapOf("id" to report.id))).path("report").path("createdByAgent").asString())

        val source = telemetry.create(TelemetrySourceSaveRequest(project.project.id, "noisy", TelemetryKind.OTLP_PUSH)).source
        telemetry.setMonitoring(source.id, MonitoringRequest(enabled = true))
        val long = "x".repeat(3_000)
        val records = (1..60).joinToString(",") { i ->
            """{"timeUnixNano":"${1765600000000000000 + i * 1_000_000_000L}","severityText":"ERROR","body":{"stringValue":"failure $i $long"}}"""
        }
        val otlp = """{"resourceLogs":[{"scopeLogs":[{"logRecords":[$records]}]}]}"""
        assertEquals(200, mvc.perform(post("/api/v1/otlp/v1/logs").header("X-Api-Key", project.apiKey)
            .contentType(MediaType.APPLICATION_JSON).content(otlp)).andReturn().response.status)

        val out = text(call(token, "get_app_logs", mapOf("appId" to source.id, "limit" to 500)))
        assertTrue(out.length < 45_000, "cut to the budget, was ${out.length}")
        val lines = out.lines()
        assertTrue(lines[0].startsWith("App ${source.id}: 60 of 60 buffered lines match; showing the newest "), lines[0])
        assertTrue(lines[0].endsWith("(size limit reached: narrow with since, contains or minLevel)."), lines[0])
        assertTrue(lines.last().contains("failure 60 ") && lines.last().endsWith(" …[cut]"), "newest last, long lines cut")
    }

    private val ping = mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "ping")

    @Test
    fun `a new password ends the user's agent access`() {
        val name = "agent-reset-${unique()}"
        val user = users.create(name, "agent-password-123", Role.USER)
        val token = personalToken(client.login(name, "agent-password-123"), listOf("reports:read"))
        assertEquals(200, mcp(token, ping).status)
        users.resetPassword(user.id, "agent-password-456")
        assertEquals(401, mcp(token, ping).status)

        val second = personalToken(client.login(name, "agent-password-456"), listOf("reports:read"))
        users.changeOwnPassword(name, "agent-password-456", "agent-password-789")
        assertEquals(401, mcp(second, ping).status)
    }

    @Test
    fun `many pending sign-ins do not block new ones`() {
        val row = clientRows.save(OAuthClient("flood-${unique()}", "flood", "http://localhost/cb"))
        val params = mapOf("client_id" to row.clientId, "response_type" to "code", "code_challenge" to "c".repeat(43), "code_challenge_method" to "S256")
        repeat(OAuthService.MAX_PENDING + 5) { oauth.authorize(params) }
        val last = assertIs<AuthorizeOutcome.Consent>(oauth.authorize(params))
        assertEquals("flood", oauth.describe("admin", last.requestId).clientName)
    }

    @Test
    fun `clients that were in use survive the cleanup`() {
        val old = Instant.now().minus(Duration.ofDays(400))
        fun row(lastUsed: Instant?) = clientRows.save(OAuthClient("c-${unique()}", "c", "http://localhost/cb", old, lastUsed)).id!!
        val abandoned = row(null)
        val recent = row(Instant.now().minus(Duration.ofDays(60)))
        val unused = row(old)
        access.cleanUp()
        assertEquals(listOf(false, true, false), listOf(abandoned, recent, unused).map(clientRows::existsById))
    }

    @Test
    fun `recording the last use does not undo a concurrent refresh`() {
        val row = clientRows.save(OAuthClient("r-${unique()}", "r", "http://localhost/cb"))
        val admin = users.findByUsername("admin")!!
        val first = access.issueGrant(admin.id, row, setOf(AgentScope.REPORTS_READ), null)
        val second = tx.execute {
            val stale = tokenRows.findByTokenHash(AccessTokenService.hash(first.accessToken))!!
            val refreshed = CompletableFuture.supplyAsync { access.refresh(row, first.refreshToken) }.join()
            tokenRows.touch(stale.id!!, Instant.now())
            refreshed
        }!!
        assertNull(access.authenticate(first.accessToken))
        assertNotNull(access.authenticate(second.accessToken))
        assertNotNull(tokenRows.findByTokenHash(AccessTokenService.hash(second.accessToken))!!.lastUsedAt)
    }

    @Test
    fun `reports with long fields are readable`() {
        val project = projects.create("mcp-long-${unique()}")
        val trace = "java.lang.IllegalStateException: top\n" + "\tat com.shop.\"Cart\".total(Cart.kt:7)\n".repeat(2_500) + "Caused by: root cause"
        val res = mvc.perform(
            post("/api/v1/reports").header("X-Api-Key", project.apiKey).contentType(MediaType.APPLICATION_JSON).content(
                json.writeValueAsString(mapOf("title" to "Long", "description" to "d\n".repeat(9_000), "reproSteps" to "r\n".repeat(9_000), "stackTrace" to trace)),
            ),
        ).andReturn().response
        assertTrue(res.status in 200..299, res.contentAsString)
        val id = json.readTree(res.contentAsString).path("id").asLong()
        val result = call(personalToken(client.login(), listOf("reports:read")), "get_report", mapOf("id" to id))
        assertFalse(result.path("isError").asBoolean(), text(result).take(200))
        val stack = data(result).path("report").path("stackTrace").asString()
        assertTrue(stack.startsWith("java.lang.IllegalStateException: top") && stack.endsWith("Caused by: root cause"))
        assertContains(stack, "characters cut")
    }

    @Test
    fun `batches are answered for versions that have them`() {
        val token = personalToken(client.login(), listOf("reports:read"))
        fun batch(body: String, version: String? = null) = mvc.perform(
            post("/mcp").contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer $token").content(body)
                .apply { if (version != null) header("MCP-Protocol-Version", version) },
        ).andReturn().response
        val two = """[{"jsonrpc":"2.0","id":1,"method":"tools/list"},{"jsonrpc":"2.0","method":"notifications/x"},{"jsonrpc":"2.0","id":2,"method":"ping"}]"""
        assertEquals(listOf(1, 2), json.readTree(batch(two).contentAsString).list().map { it.path("id").asInt() })
        assertEquals(202, batch("""[{"jsonrpc":"2.0","method":"notifications/x"}]""").status)
        assertEquals(-32600, json.readTree(batch("[]").contentAsString).path("error").path("code").asInt())
        assertEquals(-32600, json.readTree(batch(two, "2025-06-18").contentAsString).path("error").path("code").asInt())
    }
}
