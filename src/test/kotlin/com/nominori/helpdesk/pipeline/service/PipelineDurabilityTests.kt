package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.ExecStatus
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.service.ReportService
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** ADR-0003: durable events, idempotent re-runs, retry/backoff and the startup sweep. External HTTP is a local stub. */
@SpringBootTest
class PipelineDurabilityTests(
    @Autowired val projects: ProjectService,
    @Autowired val pipeline: PipelineService,
    @Autowired val reports: ReportService,
    @Autowired val connections: ConnectionService,
    @Autowired val sweep: PipelineStartupSweep,
    @Autowired val jdbc: JdbcTemplate,
) {
    private class Hit(val path: String, val body: String)

    private val hits = CopyOnWriteArrayList<Hit>()

    /** Scripted status codes per path; once used up, a path answers 200. */
    private val scripted = ConcurrentHashMap<String, ConcurrentLinkedQueue<Int>>()

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val path = ex.requestURI.rawPath
            hits += Hit(path, ex.requestBody.readBytes().decodeToString())
            val status = scripted[path]?.poll() ?: 200
            val body = (if (path.endsWith("/issues")) """{"html_url":"https://github.example/o/r/issues/1"}""" else "ok")
                .toByteArray()
            ex.sendResponseHeaders(status, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        start()
    }

    @AfterEach
    fun stop() = server.stop(0)

    private fun base() = "http://127.0.0.1:${server.address.port}"
    private fun hitsOn(path: String) = hits.filter { it.path == path }
    private fun script(path: String, vararg statuses: Int) {
        scripted[path] = ConcurrentLinkedQueue(statuses.toList())
    }

    private fun newProject(): ProjectDto = projects.create("dur-" + UUID.randomUUID().toString().take(8)).project
    private fun name() = UUID.randomUUID().toString().take(8)

    private fun httpStep(project: ProjectDto, path: String, body: String = "{}", stop: Boolean = false) {
        val conn = connections.save(
            ConnectionSaveRequest(null, "h-" + name(), ConnectionType.CUSTOM_HTTP, null, mapOf("url" to base() + path))
        )
        pipeline.save(
            StepSaveRequest(project.id, null, StepType.CUSTOM_HTTP, conn.id, mapOf("method" to "POST", "body" to body), stopOnFailure = stop)
        )
    }

    private fun githubStep(project: ProjectDto) {
        val conn = connections.save(
            ConnectionSaveRequest(null, "g-" + name(), ConnectionType.GITHUB, null, mapOf("token" to "tok", "apiUrl" to base()))
        )
        pipeline.save(StepSaveRequest(project.id, null, StepType.GITHUB, conn.id, mapOf("repo" to "o/r")))
    }

    private fun accept(project: ProjectDto) = reports.accept(project, ReportRequest(projectName = project.name, title = "t")).id

    private fun awaitStatus(id: Long, vararg wanted: ReportStatus = arrayOf(ReportStatus.DONE, ReportStatus.FAILED)): ReportStatus {
        repeat(100) {
            val s = reports.detail(id)!!.status
            if (s in wanted) return s
            Thread.sleep(50)
        }
        return reports.detail(id)!!.status
    }

    /** Completed / incomplete publications of [eventClass] for one report. */
    private fun publications(eventClass: String, reportId: Long, completed: Boolean): Int = jdbc.queryForObject(
        "select count(*) from event_publication where event_type = ? and serialized_event like ? and completion_date is " +
            (if (completed) "not null" else "null"),
        Int::class.java, eventClass, "%\"reportId\":$reportId}%",
    )!!

    private fun awaitCompleted(eventClass: String, reportId: Long): Int {
        repeat(100) {
            if (publications(eventClass, reportId, completed = true) > 0) return publications(eventClass, reportId, true)
            Thread.sleep(50)
        }
        return publications(eventClass, reportId, completed = true)
    }

    @Test
    fun `report event is stored in the publication registry and completed after the run`() {
        val project = newProject()
        httpStep(project, "/durable")
        val id = accept(project)
        assertEquals(ReportStatus.DONE, awaitStatus(id))
        assertEquals(1, awaitCompleted("com.nominori.helpdesk.report.event.ReportAttachedEvent", id))
        assertEquals(0, publications("com.nominori.helpdesk.report.event.ReportAttachedEvent", id, completed = false))
    }

    @Test
    fun `re-run skips steps that already succeeded and restores their url`() {
        val project = newProject()
        githubStep(project)
        httpStep(project, "/after", """{"issue":"{{steps.github.url}}"}""")
        script("/after", 400) // permanent: fails the first run without retry

        val id = accept(project)
        assertEquals(ReportStatus.FAILED, awaitStatus(id))
        assertEquals(1, hitsOn("/repos/o/r/issues").size)
        assertEquals(1, hitsOn("/after").size)

        pipeline.rerun(id)
        assertEquals(1, awaitCompleted(PipelineRunRequestedEvent::class.java.name, id))
        assertEquals(ReportStatus.DONE, reports.detail(id)!!.status)
        assertEquals(1, hitsOn("/repos/o/r/issues").size, "a succeeded step must not create a second issue")
        val after = hitsOn("/after")
        assertEquals(2, after.size)
        assertTrue(after.last().body.contains("https://github.example/o/r/issues/1"), after.last().body)
        assertEquals(
            listOf(ExecStatus.SUCCESS, ExecStatus.FAILED, ExecStatus.SUCCESS),
            pipeline.executions(id).map { it.status },
        )
    }

    @Test
    fun `transient failures are retried with backoff until the step succeeds`() {
        val project = newProject()
        httpStep(project, "/flaky")
        script("/flaky", 503, 429)
        val id = accept(project)
        assertEquals(ReportStatus.DONE, awaitStatus(id))
        assertEquals(3, hitsOn("/flaky").size)
        assertEquals(listOf(ExecStatus.SUCCESS), pipeline.executions(id).map { it.status })
    }

    @Test
    fun `transient failures end in FAILED after the last attempt`() {
        val project = newProject()
        httpStep(project, "/down")
        script("/down", 502, 502, 502, 502)
        val id = accept(project)
        assertEquals(ReportStatus.FAILED, awaitStatus(id))
        assertEquals(3, hitsOn("/down").size) // max-attempts in the test configuration
        val exec = pipeline.executions(id).single()
        assertEquals(ExecStatus.FAILED, exec.status)
        assertTrue(exec.message!!.contains("after 3 attempts"), exec.message)
    }

    @Test
    fun `permanent failures are not retried`() {
        val project = newProject()
        httpStep(project, "/bad")
        script("/bad", 422)
        val id = accept(project)
        assertEquals(ReportStatus.FAILED, awaitStatus(id))
        assertEquals(1, hitsOn("/bad").size)
    }

    @Test
    fun `startup sweep re-queues a report left PROCESSING without pending work`() {
        val project = newProject()
        httpStep(project, "/swept")
        // a report whose run died: PROCESSING, but no pipeline event is pending for it
        val id = reports.createManual(CreateIssueRequest(project.id, "stuck", runPipeline = false)).id
        reports.updateStatus(id, ReportStatus.PROCESSING)

        assertTrue(id in sweep.sweep())
        assertEquals(ReportStatus.DONE, awaitStatus(id))
        assertEquals(1, hitsOn("/swept").size)
        assertTrue(id !in sweep.sweep())
    }
}
