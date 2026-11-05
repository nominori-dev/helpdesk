package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.repository.ConnectionRepository
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.ExecStatus
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.model.ReportStatus
import com.nominori.helpdesk.report.model.Severity
import com.nominori.helpdesk.report.repository.BugReportRepository
import com.nominori.helpdesk.report.service.ReportService
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@SpringBootTest
class PipelineEndToEndTests(
    @Autowired val projects: ProjectService,
    @Autowired val pipeline: PipelineService,
    @Autowired val reports: ReportService,
    @Autowired val reportRepo: BugReportRepository,
    @Autowired val connections: ConnectionService,
    @Autowired val connectionRepo: ConnectionRepository,
) {
    private val received = CopyOnWriteArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            received += ex.requestBody.readBytes().decodeToString()
            val ok = "ok".toByteArray()
            ex.sendResponseHeaders(200, ok.size.toLong())
            ex.responseBody.use { it.write(ok) }
        }
        start()
    }

    @AfterEach
    fun stop() = server.stop(0)

    private fun customConnection(path: String, headers: String = "") = connections.save(
        ConnectionSaveRequest(
            null, "c-" + UUID.randomUUID().toString().take(8), ConnectionType.CUSTOM_HTTP, null,
            mapOf("url" to "http://127.0.0.1:${server.address.port}$path", "headers" to headers),
        )
    )

    private fun httpStep(projectId: Long, connectionId: Long, body: String = "{}", minSeverity: Severity? = null, stop: Boolean = false) =
        pipeline.save(
            StepSaveRequest(projectId, null, StepType.CUSTOM_HTTP, connectionId, mapOf("method" to "POST", "body" to body), minSeverity, stop)
        )

    private fun awaitStatus(id: Long, vararg wanted: ReportStatus): ReportStatus {
        repeat(100) {
            val s = reportRepo.findById(id).get().status
            if (s in wanted) return s
            Thread.sleep(100)
        }
        return reportRepo.findById(id).get().status
    }

    @Test
    fun `attached report triggers pipeline with anonymised payload and encrypted secrets`() {
        val name = "e2e-" + UUID.randomUUID().toString().take(8)
        val issued = projects.create(name)
        val conn = customConnection("/hook", "Authorization: Bearer topsecret")
        // Secrets are encrypted at rest (in the connection) and never exposed back to the UI.
        val stored = connectionRepo.findById(conn.id).get().config
        assertFalse(stored.contains("topsecret"))
        assertTrue(stored.contains("enc:"))
        assertEquals("", conn.values["headers"])
        httpStep(issued.project.id, conn.id, """{"title":"{{report.title}}","desc":"{{report.description}}","md":"{{summary}}"}""")

        val accepted = reports.accept(
            issued.project,
            ReportRequest(
                projectName = name, title = "Crash for bob@corp.com", severity = Severity.HIGH,
                description = "Opened /Users/bob/file from 10.1.2.3", reproSteps = "1. click",
            )
        )
        assertEquals(ReportStatus.DONE, awaitStatus(accepted.id, ReportStatus.DONE, ReportStatus.FAILED))

        val payload = received.single()
        assertFalse(payload.contains("bob@corp.com") || payload.contains("10.1.2.3") || payload.contains("/Users/bob"), payload)
        assertTrue(payload.contains("[EMAIL]") && payload.contains("[IP]"), payload)
        val exec = pipeline.executions(accepted.id).single()
        assertEquals(ExecStatus.SUCCESS, exec.status)
    }

    @Test
    fun `severity condition skips step and unreachable target marks report failed`() {
        val name = "e2e-" + UUID.randomUUID().toString().take(8)
        val issued = projects.create(name)
        val pid = issued.project.id
        httpStep(pid, customConnection("/skipped").id, minSeverity = Severity.CRITICAL)
        val unreachable = connections.save(
            ConnectionSaveRequest(null, "u-" + UUID.randomUUID().toString().take(8), ConnectionType.CUSTOM_HTTP, null, mapOf("url" to "http://127.0.0.1:1/unreachable"))
        )
        httpStep(pid, unreachable.id, stop = true)

        val accepted = reports.accept(issued.project, ReportRequest(projectName = name, title = "x", severity = Severity.LOW))
        assertEquals(ReportStatus.FAILED, awaitStatus(accepted.id, ReportStatus.DONE, ReportStatus.FAILED))
        assertTrue(received.isEmpty())
        val statuses = pipeline.executions(accepted.id).map { it.status }
        assertEquals(listOf(ExecStatus.SKIPPED, ExecStatus.FAILED), statuses)
    }

    @Test
    fun `default project reports are not auto processed until attached manually`() {
        val name = "e2e-" + UUID.randomUUID().toString().take(8)
        val target = projects.create(name)
        val accepted = reports.accept(projects.default(), ReportRequest(projectName = "old-name", title = "legacy"))
        assertEquals(ReportStatus.MANUAL, accepted.status)
        reports.assign(accepted.id, target.project.id)
        assertEquals(ReportStatus.DONE, awaitStatus(accepted.id, ReportStatus.DONE, ReportStatus.FAILED))
    }
}
