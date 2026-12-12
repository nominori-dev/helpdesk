package com.nominori.helpdesk.pipeline.action

import com.nominori.helpdesk.connection.dto.ExternalIssueRef
import com.nominori.helpdesk.connection.provider.CustomHttpConnectionProvider
import com.nominori.helpdesk.connection.provider.GithubConnectionProvider
import com.nominori.helpdesk.connection.provider.GitlabConnectionProvider
import com.nominori.helpdesk.connection.provider.HttpSupport
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HandlersTest {
    private val json = JsonMapper.builder().findAndAddModules().build()
    private val http = HttpSupport(json)

    private class Captured(val method: String, val path: String, val headers: Map<String, String>, val body: String)

    private val captured = mutableListOf<Captured>()
    private var server: HttpServer? = null

    private fun start(status: Int, response: String): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { ex: HttpExchange ->
            captured += Captured(
                ex.requestMethod, ex.requestURI.rawPath,
                ex.requestHeaders.entries.associate { it.key.lowercase() to it.value.first() },
                ex.requestBody.readBytes().decodeToString(),
            )
            val bytes = response.toByteArray()
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        s.start()
        server = s
        return "http://127.0.0.1:${s.address.port}"
    }

    @AfterTest
    fun stop() = server?.stop(0).let { }

    private fun ctx() = ActionContext(
        mutableMapOf(
            "report.title" to "Crash \"on\" save",
            "report.severity" to "HIGH",
            "summary" to "# Crash\nline2",
        )
    )

    @Test
    fun `github creates issue with connection token and returns html_url`() {
        val base = start(201, """{"html_url":"https://github.com/o/r/issues/7"}""")
        val result = GithubActionHandler(http).execute(
            ctx(), mapOf("token" to "tok", "apiUrl" to base), mapOf("repo" to "o/r", "labels" to "bug, auto")
        )
        assertTrue(result.success, result.message)
        assertEquals("https://github.com/o/r/issues/7", result.url)
        val req = captured.single()
        assertEquals("/repos/o/r/issues", req.path)
        assertEquals("Bearer tok", req.headers["authorization"])
        val body = json.readTree(req.body)
        assertEquals("Crash \"on\" save", body["title"].asString())
        assertEquals(2, body["labels"].size())
        assertEquals("bug", body["labels"][0].asString())
        assertEquals("auto", body["labels"][1].asString())
    }

    @Test
    fun `created issues carry their reference for status sync`() {
        val gh = start(201, """{"html_url":"https://github.com/o/r/issues/7","number":7}""")
        val ghResult = GithubActionHandler(http).execute(ctx(), mapOf("token" to "t", "apiUrl" to gh), mapOf("repo" to "o/r"))
        assertEquals(ExternalIssueRef("o/r", 7), ghResult.externalRef)
        stop()

        val gl = start(201, """{"web_url":"https://gitlab.example/g/p/-/issues/3","iid":3,"project_id":42}""")
        val glResult = GitlabActionHandler(http).execute(ctx(), mapOf("baseUrl" to gl, "token" to "t"), mapOf("projectId" to "g/p"))
        assertEquals(ExternalIssueRef("42", 3), glResult.externalRef)
    }

    @Test
    fun `gitlab encodes project path and uses private token`() {
        val base = start(201, """{"web_url":"https://gitlab.example/g/p/-/issues/3"}""")
        val result = GitlabActionHandler(http).execute(
            ctx(), mapOf("baseUrl" to base, "token" to "glpat-x"), mapOf("projectId" to "group/proj")
        )
        assertTrue(result.success, result.message)
        assertEquals("https://gitlab.example/g/p/-/issues/3", result.url)
        assertEquals("/api/v4/projects/group%2Fproj/issues", captured.single().path)
        assertEquals("glpat-x", captured.single().headers["private-token"])
    }

    @Test
    fun `custom http renders json-escaped template and connection headers`() {
        val base = start(200, "ok")
        val result = CustomHttpActionHandler(http).execute(
            ctx().also { it.vars["steps.github.url"] = "https://x/1" },
            mapOf("url" to "$base/hook", "headers" to "Authorization: Bearer abc\nX-Team: core"),
            mapOf(
                "method" to "POST",
                "body" to """{"t":"{{report.title}}","md":"{{summary}}","gh":"{{steps.github.url}}"}""",
            )
        )
        assertTrue(result.success, result.message)
        val req = captured.single()
        assertEquals("Bearer abc", req.headers["authorization"])
        assertEquals("core", req.headers["x-team"])
        val body = json.readTree(req.body)
        assertEquals("Crash \"on\" save", body["t"].asString())
        assertEquals("# Crash\nline2", body["md"].asString())
        assertEquals("https://x/1", body["gh"].asString())
    }

    @Test
    fun `client errors fail without retry and non-http urls are rejected`() {
        val base = start(404, "nope")
        val r = CustomHttpActionHandler(http).execute(ctx(), mapOf("url" to "$base/x"), mapOf("body" to "{}"))
        assertFalse(r.success)
        assertTrue(r.message.startsWith("HTTP 404"))
        assertEquals(1, captured.size)

        val bad = CustomHttpActionHandler(http).execute(ctx(), mapOf("url" to "file:///etc/passwd"), mapOf("body" to "{}"))
        assertFalse(bad.success)
    }

    @Test
    fun `failures are classified as retryable only for 5xx, 429 and network errors`() {
        fun retryable(code: Int): Boolean {
            stop()
            val base = start(code, "x")
            return CustomHttpActionHandler(http).execute(ctx(), mapOf("url" to "$base/x"), mapOf("body" to "{}")).retryable
        }
        assertTrue(retryable(503))
        assertTrue(retryable(500))
        assertTrue(retryable(429))
        assertFalse(retryable(400))
        assertFalse(retryable(401))
        assertFalse(retryable(404))
        val refused = GithubActionHandler(http).execute(ctx(), mapOf("token" to "t", "apiUrl" to "http://127.0.0.1:1"), mapOf("repo" to "o/r"))
        assertFalse(refused.success)
        assertTrue(refused.retryable, refused.message)
        val config = GithubActionHandler(http).execute(ctx(), mapOf("token" to "t"), mapOf("repo" to "not a repo"))
        assertFalse(config.success)
        assertFalse(config.retryable)
    }

    @Test
    fun `connection providers test credentials against the remote api`() {
        val gh = start(200, """{"login":"octo"}""")
        val ok = GithubConnectionProvider(http).test(mapOf("token" to "tok", "apiUrl" to gh))
        assertTrue(ok.success, ok.message)
        assertTrue(ok.message.contains("octo"))
        assertEquals("/user", captured.last().path)
        server?.stop(0)

        val gl = start(200, """{"name":"ci","scopes":["api"]}""")
        val ok2 = GitlabConnectionProvider(http).test(mapOf("token" to "glpat", "baseUrl" to gl))
        assertTrue(ok2.success, ok2.message)
        assertEquals("/api/v4/personal_access_tokens/self", captured.last().path)
        assertEquals("glpat", captured.last().headers["private-token"])
    }

    @Test
    fun `custom http connection test only validates and never sends a request`() {
        val base = start(200, "ok")
        assertTrue(CustomHttpConnectionProvider(http).test(mapOf("url" to "$base/x", "headers" to "X-A: b")).success)
        assertFalse(CustomHttpConnectionProvider(http).test(mapOf("url" to "ftp://x")).success)
        assertFalse(CustomHttpConnectionProvider(http).test(mapOf("url" to "$base/x", "headers" to "garbage")).success)
        assertTrue(captured.isEmpty())
    }
}
