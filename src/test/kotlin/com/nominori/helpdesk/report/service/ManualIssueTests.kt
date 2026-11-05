package com.nominori.helpdesk.report.service

import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.model.ReportSource
import com.nominori.helpdesk.report.model.ReportStatus
import com.nominori.helpdesk.report.model.Severity
import com.nominori.helpdesk.report.model.WorkflowStatus
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest
class ManualIssueTests(
    @Autowired val reports: ReportService,
    @Autowired val projects: ProjectService,
    @Autowired val connections: ConnectionService,
    @Autowired val pipeline: PipelineService,
) {
    private val received = CopyOnWriteArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            received += ex.requestBody.readBytes().decodeToString()
            ex.sendResponseHeaders(200, 2)
            ex.responseBody.use { it.write("ok".toByteArray()) }
        }
        start()
    }

    @AfterEach
    fun stop() = server.stop(0)

    private fun newProject() = projects.create("manual-" + UUID.randomUUID().toString().take(8)).project

    @Test
    fun `manual issue is stored with source MANUAL, workflow OPEN and no pipeline run by default`() {
        val project = newProject()
        val accepted = reports.createManual(CreateIssueRequest(project.id, "  Typo on login page ", "desc", Severity.LOW))
        assertEquals(ReportStatus.MANUAL, accepted.status)
        val d = assertNotNull(reports.detail(accepted.id))
        assertEquals("Typo on login page", d.title)
        assertEquals(ReportSource.MANUAL, d.source)
        assertEquals(WorkflowStatus.OPEN, d.workflowStatus)
        assertTrue(d.summaryMarkdown!!.contains("Typo on login page"))
        assertTrue(pipeline.executions(accepted.id).isEmpty())
    }

    @Test
    fun `manual issue can run the project pipeline`() {
        val project = newProject()
        val conn = connections.save(
            ConnectionSaveRequest(
                null, "m-" + UUID.randomUUID().toString().take(8), ConnectionType.CUSTOM_HTTP, null,
                mapOf("url" to "http://127.0.0.1:${server.address.port}/hook"),
            )
        )
        pipeline.save(StepSaveRequest(project.id, null, StepType.CUSTOM_HTTP, conn.id, mapOf("method" to "POST", "body" to """{"t":"{{report.title}}"}""")))

        val accepted = reports.createManual(CreateIssueRequest(project.id, "Needs a ticket", runPipeline = true))
        assertEquals(ReportStatus.NEW, accepted.status)
        repeat(100) { if (reports.detail(accepted.id)!!.status == ReportStatus.NEW || reports.detail(accepted.id)!!.status == ReportStatus.PROCESSING) Thread.sleep(100) }
        assertEquals(ReportStatus.DONE, reports.detail(accepted.id)!!.status)
        assertTrue(received.single().contains("Needs a ticket"))
    }

    @Test
    fun `invalid manual issues are rejected`() {
        val project = newProject()
        assertFailsWith<IllegalArgumentException> { reports.createManual(CreateIssueRequest(project.id, "   ")) }
        assertFailsWith<IllegalArgumentException> { reports.createManual(CreateIssueRequest(-1, "title")) }
    }

    @Test
    fun `workflow status moves and board groups per project or globally`() {
        val a = newProject()
        val b = newProject()
        val ia = reports.createManual(CreateIssueRequest(a.id, "in A")).id
        val ib = reports.createManual(CreateIssueRequest(b.id, "in B")).id
        // an API report is on the board too, starting OPEN
        val viaApi = reports.accept(projects.default(), ReportRequest(projectName = b.name, title = "api report")).id

        reports.moveToWorkflow(ia, WorkflowStatus.IN_PROGRESS)
        assertEquals(WorkflowStatus.IN_PROGRESS, reports.detail(ia)!!.workflowStatus)

        assertEquals(setOf(ia), reports.board(a.id).map { it.id }.toSet())
        assertEquals(setOf(ib, viaApi), reports.board(b.id).map { it.id }.toSet())
        val all = reports.board(null).map { it.id }
        assertTrue(all.containsAll(listOf(ia, ib, viaApi)))
        assertEquals(WorkflowStatus.IN_PROGRESS, reports.board(null).first { it.id == ia }.workflowStatus)
        assertFailsWith<IllegalArgumentException> { reports.moveToWorkflow(Long.MAX_VALUE, WorkflowStatus.CLOSED) }
    }
}
