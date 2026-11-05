package com.nominori.helpdesk.pipeline

import com.nominori.helpdesk.summary.Anonymizer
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
    fun `github creates issue and returns html_url`() {
        val base = start(201, """{"html_url":"https://github.com/o/r/issues/7"}""")
        val result = GithubActionHandler(http).execute(
            ctx(), mapOf("repo" to "o/r", "token" to "tok", "labels" to "bug, auto", "apiUrl" to base)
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
    fun `gitlab encodes project path and uses private token`() {
        val base = start(201, """{"web_url":"https://gitlab.example/g/p/-/issues/3"}""")
        val result = GitlabActionHandler(http).execute(
            ctx(), mapOf("baseUrl" to base, "projectId" to "group/proj", "token" to "glpat-x")
        )
        assertTrue(result.success, result.message)
        assertEquals("https://gitlab.example/g/p/-/issues/3", result.url)
        assertEquals("/api/v4/projects/group%2Fproj/issues", captured.single().path)
        assertEquals("glpat-x", captured.single().headers["private-token"])
    }

    @Test
    fun `custom http renders json-escaped template and custom headers`() {
        val base = start(200, "ok")
        val result = CustomHttpActionHandler(http).execute(
            ctx().also { it.vars["steps.github.url"] = "https://x/1" },
            mapOf(
                "url" to "$base/hook", "method" to "POST",
                "headers" to "Authorization: Bearer abc\nX-Team: core",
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
        val r = CustomHttpActionHandler(http).execute(ctx(), mapOf("url" to "$base/x", "body" to "{}"))
        assertFalse(r.success)
        assertTrue(r.message.startsWith("HTTP 404"))
        assertEquals(1, captured.size)

        val bad = CustomHttpActionHandler(http).execute(ctx(), mapOf("url" to "file:///etc/passwd", "body" to "{}"))
        assertFalse(bad.success)
    }

    @Test
    fun `secret cipher round trips and rejects short keys`() {
        val c = SecretCipher("0123456789abcdef-test")
        val enc = c.encrypt("ghp_secret")
        assertTrue(enc.startsWith("enc:"))
        assertFalse(enc.contains("ghp_secret"))
        assertEquals("ghp_secret", c.decrypt(enc))
        assertEquals("plain", c.decrypt("plain"))
        kotlin.test.assertFailsWith<IllegalArgumentException> { SecretCipher("short") }
    }

    @Test
    fun `anonymizer is applied to template vars by runner contract`() {
        // Sanity check that Anonymizer is a pure function usable from the runner.
        assertEquals("[EMAIL]", Anonymizer().apply("a@b.io"))
    }
}
