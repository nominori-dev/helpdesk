package com.nominori.helpdesk.issuesync.tracker

import com.nominori.helpdesk.connection.provider.HttpSupport
import com.nominori.helpdesk.issuesync.model.ExternalState
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.sun.net.httpserver.HttpServer
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.util.HexFormat
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackersTest {
    private val http = HttpSupport(JsonMapper.builder().findAndAddModules().build())
    private val github = GithubTracker(http)
    private val gitlab = GitlabTracker(http)

    private fun headers(vararg pairs: Pair<String, String>) =
        Headers { name -> pairs.firstOrNull { it.first.equals(name, true) }?.second }

    private fun hmac(body: String, key: String) = "sha256=" + HexFormat.of().formatHex(
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key.toByteArray(), "HmacSHA256")) }
            .doFinal(body.toByteArray())
    )

    @Test
    fun `github signature must match the raw body`() {
        val body = """{"action":"closed"}"""
        assertTrue(github.verify(headers("X-Hub-Signature-256" to hmac(body, "k")), body.toByteArray(), "k"))
        assertFalse(github.verify(headers("X-Hub-Signature-256" to hmac(body, "k")), "$body ".toByteArray(), "k"))
        assertFalse(github.verify(headers("X-Hub-Signature-256" to hmac(body, "other")), body.toByteArray(), "k"))
        assertFalse(github.verify(headers(), body.toByteArray(), "k"))
    }

    @Test
    fun `github close reasons map to board columns`() {
        fun parse(action: String, reason: String = "") = github.parse(
            headers("X-GitHub-Event" to "issues"),
            """{"action":"$action","issue":{"number":5,"state_reason":"$reason"},"repository":{"full_name":"o/r"}}"""
                .toByteArray(),
        )
        assertEquals(WorkflowStatus.RESOLVED, parse("closed", "completed")?.workflow)
        assertEquals(WorkflowStatus.CLOSED, parse("closed", "not_planned")?.workflow)
        assertEquals(ExternalState.OPEN, parse("reopened")?.state)
        assertNull(parse("labeled"))
    }

    @Test
    fun `gitlab token is compared exactly and close and reopen are mapped`() {
        assertTrue(gitlab.verify(headers("X-Gitlab-Token" to "t0k"), ByteArray(0), "t0k"))
        assertFalse(gitlab.verify(headers("X-Gitlab-Token" to "t0k "), ByteArray(0), "t0k"))
        assertFalse(gitlab.verify(headers(), ByteArray(0), "t0k"))

        fun parse(action: String) = gitlab.parse(
            headers("X-Gitlab-Event" to "Issue Hook"),
            """{"object_attributes":{"iid":3,"action":"$action","project_id":42},
               "project":{"id":42,"path_with_namespace":"g/p"}}""".toByteArray(),
        )
        val closed = parse("close")!!
        assertEquals(setOf("42", "g/p"), closed.projects)
        assertEquals(WorkflowStatus.RESOLVED, closed.workflow)
        assertEquals(WorkflowStatus.OPEN, parse("reopen")?.workflow)
        assertNull(parse("update"))
    }

    private var server: HttpServer? = null

    @AfterTest
    fun stop() = server?.stop(0).let { }

    @Test
    fun `gitlab state and hook calls use the encoded project path and token`() {
        val seen = mutableListOf<String>()
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                seen += "${ex.requestMethod} ${ex.requestURI.rawPath} ${ex.requestHeaders.getFirst("PRIVATE-TOKEN")} " +
                    ex.requestBody.readBytes().decodeToString()
                ex.sendResponseHeaders(200, 2)
                ex.responseBody.use { it.write("{}".toByteArray()) }
            }
            start()
        }
        server = s
        val conn = mapOf("baseUrl" to "http://127.0.0.1:${s.address.port}", "token" to "pat")
        gitlab.setState(conn, "g/p", 3, WorkflowStatus.RESOLVED)
        gitlab.registerHook(conn, "g/p", "https://hd.example/api/v1/hooks/1", "sec")
        assertTrue(seen[0].startsWith("PUT /api/v4/projects/g%2Fp/issues/3 pat"), seen[0])
        assertTrue(seen[0].contains("\"close\""), seen[0])
        assertTrue(seen[1].startsWith("POST /api/v4/projects/g%2Fp/hooks pat"), seen[1])
        assertTrue(seen[1].contains("\"issues_events\":true") && seen[1].contains("\"token\":\"sec\""), seen[1])
    }
}
