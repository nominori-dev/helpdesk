package com.nominori.helpdesk.issuesync

import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.issuesync.model.ExternalState
import com.nominori.helpdesk.issuesync.service.IssueSyncService
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.repository.BugReportRepository
import com.nominori.helpdesk.report.service.ReportService
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.net.InetSocketAddress
import java.util.HexFormat
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** ADR-0006: a GitHub issue created by the pipeline is linked, and its status syncs both ways without echoing. */
@SpringBootTest
@AutoConfigureMockMvc
class IssueSyncEndToEndTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val pipeline: PipelineService,
    @Autowired val reports: ReportService,
    @Autowired val reportRepo: BugReportRepository,
    @Autowired val connections: ConnectionService,
    @Autowired val sync: IssueSyncService,
) {
    private class Call(val method: String, val path: String, val body: String)

    private val calls = CopyOnWriteArrayList<Call>()
    private val github = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            calls += Call(ex.requestMethod, ex.requestURI.rawPath, ex.requestBody.readBytes().decodeToString())
            val body = if (ex.requestMethod == "POST") """{"html_url":"https://github.com/o/r/issues/7","number":7}"""
            else "{}"
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(if (ex.requestMethod == "POST") 201 else 200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }

    @AfterEach
    fun stop() = github.stop(0)

    private val secret = "webhook-secret-123"

    private fun sign(body: String, key: String = secret): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key.toByteArray(), "HmacSHA256")) }
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.toByteArray()))
    }

    private fun deliver(connectionId: Long, body: String, signature: String?, event: String = "issues") = mvc.perform(
        post("/api/v1/hooks/$connectionId").contentType(MediaType.APPLICATION_JSON).content(body)
            .header("X-GitHub-Event", event)
            .apply { if (signature != null) header("X-Hub-Signature-256", signature) }
    )

    private fun closedPayload(number: Long = 7, reason: String = "completed") =
        """{"action":"closed","issue":{"number":$number,"state_reason":"$reason"},"repository":{"full_name":"o/r"}}"""

    private fun <T> await(probe: () -> T, done: (T) -> Boolean): T {
        repeat(100) {
            val v = probe()
            if (done(v)) return v
            Thread.sleep(50)
        }
        return probe()
    }

    /** A project whose pipeline creates GitHub issues on the fake server, and one processed report. */
    private fun setup(): Pair<Long, Long> {
        val name = "sync-" + UUID.randomUUID().toString().take(8)
        val issued = projects.create(name)
        val conn = connections.save(
            ConnectionSaveRequest(
                null, "gh-" + UUID.randomUUID().toString().take(8), ConnectionType.GITHUB, null,
                mapOf("token" to "tok", "apiUrl" to "http://127.0.0.1:${github.address.port}", "webhookSecret" to secret),
            )
        )
        pipeline.save(StepSaveRequest(issued.project.id, null, StepType.GITHUB, conn.id, mapOf("repo" to "o/r"), null, false))
        val report = reports.accept(issued.project, ReportRequest(projectName = name, title = "Crash"))
        await({ reportRepo.findById(report.id).get().status }) { it == ReportStatus.DONE || it == ReportStatus.FAILED }
        return conn.id to report.id
    }

    @Test
    fun `issue closed on GitHub resolves the report and is not echoed back`() {
        val (connectionId, reportId) = setup()
        val link = sync.links(reportId).single()
        assertEquals("o/r", link.project)
        assertEquals(7, link.number)
        calls.clear()

        val body = closedPayload()
        deliver(connectionId, body, sign(body)).andExpect(status().isAccepted)

        assertEquals(WorkflowStatus.RESOLVED, reportRepo.findById(reportId).get().workflowStatus)
        assertEquals(ExternalState.CLOSED, sync.links(reportId).single().state)
        Thread.sleep(300) // the async listener has run by now; it must not have patched the issue
        assertTrue(calls.none { it.method == "PATCH" }, "status change was echoed back to GitHub")
    }

    @Test
    fun `moving the report on the board reopens and closes the issue`() {
        val (connectionId, reportId) = setup()
        val body = closedPayload()
        deliver(connectionId, body, sign(body)).andExpect(status().isAccepted)
        calls.clear()

        reports.moveToWorkflow(reportId, WorkflowStatus.IN_PROGRESS)
        val reopen = await({ calls.filter { it.method == "PATCH" } }) { it.isNotEmpty() }.single()
        assertEquals("/repos/o/r/issues/7", reopen.path)
        assertTrue(reopen.body.contains("\"open\""), reopen.body)

        calls.clear()
        reports.moveToWorkflow(reportId, WorkflowStatus.CLOSED)
        val close = await({ calls.filter { it.method == "PATCH" } }) { it.isNotEmpty() }.single()
        assertTrue(close.body.contains("not_planned"), close.body)
        assertEquals(ExternalState.CLOSED, await({ sync.links(reportId).single().state }) { it == ExternalState.CLOSED })
    }

    @Test
    fun `deliveries with a wrong or missing signature or for unknown connections are refused`() {
        val (connectionId, reportId) = setup()
        val body = closedPayload()
        deliver(connectionId, body, sign(body, "wrong")).andExpect(status().isUnauthorized)
        deliver(connectionId, body, null).andExpect(status().isUnauthorized)
        val good = sign(body)
        val tampered = good.dropLast(1) + if (good.last() == '0') "1" else "0"
        deliver(connectionId, body, tampered).andExpect(status().isUnauthorized)
        deliver(999_999, body, sign(body)).andExpect(status().isNotFound)
        assertEquals(WorkflowStatus.OPEN, reportRepo.findById(reportId).get().workflowStatus)
    }

    @Test
    fun `ping and unrelated issues are ignored`() {
        val (connectionId, reportId) = setup()
        deliver(connectionId, "{}", sign("{}"), event = "ping").andExpect(status().isNoContent)
        val other = closedPayload(number = 8)
        deliver(connectionId, other, sign(other)).andExpect(status().isNoContent)
        assertEquals(WorkflowStatus.OPEN, reportRepo.findById(reportId).get().workflowStatus)
    }
}
