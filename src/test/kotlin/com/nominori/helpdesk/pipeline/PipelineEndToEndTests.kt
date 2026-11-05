package com.nominori.helpdesk.pipeline

import com.nominori.helpdesk.project.ProjectService
import com.nominori.helpdesk.report.BugReportRepository
import com.nominori.helpdesk.report.ReportRequest
import com.nominori.helpdesk.report.ReportService
import com.nominori.helpdesk.report.ReportStatus
import com.nominori.helpdesk.report.Severity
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
    @Autowired val steps: PipelineStepRepository,
    @Autowired val executions: StepExecutionRepository,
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
        val url = "http://127.0.0.1:${server.address.port}/hook"
        val step = pipeline.save(
            issued.project.id!!, null, StepType.CUSTOM_HTTP,
            mapOf("url" to url, "method" to "POST", "headers" to "Authorization: Bearer topsecret",
                "body" to """{"title":"{{report.title}}","desc":"{{report.description}}","md":"{{summary}}"}"""),
            minSeverity = null, stopOnFailure = false, enabled = true,
        )
        // Secrets are encrypted at rest and never exposed back to the UI.
        assertFalse(steps.findById(step.id!!).get().config.contains("topsecret"))
        assertTrue(steps.findById(step.id!!).get().config.contains("enc:"))
        assertEquals("", pipeline.maskedValues(step)["headers"])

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
        val exec = executions.findByReportIdOrderByStartedAtAsc(accepted.id).single()
        assertEquals(ExecStatus.SUCCESS, exec.status)
    }

    @Test
    fun `severity condition skips step and unreachable target marks report failed`() {
        val name = "e2e-" + UUID.randomUUID().toString().take(8)
        val issued = projects.create(name)
        val pid = issued.project.id!!
        pipeline.save(pid, null, StepType.CUSTOM_HTTP,
            mapOf("url" to "http://127.0.0.1:${server.address.port}/skipped", "method" to "POST", "body" to "{}"),
            minSeverity = Severity.CRITICAL, stopOnFailure = false, enabled = true)
        pipeline.save(pid, null, StepType.CUSTOM_HTTP,
            mapOf("url" to "http://127.0.0.1:1/unreachable", "method" to "POST", "body" to "{}"),
            minSeverity = null, stopOnFailure = true, enabled = true)

        val accepted = reports.accept(issued.project, ReportRequest(projectName = name, title = "x", severity = Severity.LOW))
        assertEquals(ReportStatus.FAILED, awaitStatus(accepted.id, ReportStatus.DONE, ReportStatus.FAILED))
        assertTrue(received.isEmpty())
        val statuses = executions.findByReportIdOrderByStartedAtAsc(accepted.id).map { it.status }
        assertEquals(listOf(ExecStatus.SKIPPED, ExecStatus.FAILED), statuses)
    }

    @Test
    fun `default project reports are not auto processed until attached manually`() {
        val name = "e2e-" + UUID.randomUUID().toString().take(8)
        val target = projects.create(name)
        val accepted = reports.accept(projects.default(), ReportRequest(projectName = "old-name", title = "legacy"))
        assertEquals(ReportStatus.MANUAL, accepted.status)
        reports.assign(accepted.id, target.project.id!!)
        assertEquals(ReportStatus.DONE, awaitStatus(accepted.id, ReportStatus.DONE, ReportStatus.FAILED))
    }
}
