package com.nominori.helpdesk.report.controller.internal

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.Severity
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.web.InternalApiTestClient
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Reports have no pipeline steps here, so no external HTTP is involved. */
@SpringBootTest
@AutoConfigureMockMvc
class InternalReportControllerTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val reports: ReportService,
) {
    private val client = InternalApiTestClient(mvc)
    private val auth by lazy { client.login() }
    private lateinit var project: ProjectDto
    private var login = 0L
    private var slow = 0L
    private var other = 0L

    @BeforeEach
    fun seed() {
        project = newProject()
        login = issue("Login crash", Severity.HIGH, "NPE in auth")
        slow = issue("Slow page", Severity.LOW, "Page CRASHES on scroll")
        other = issue("Other_thing", Severity.MEDIUM, null)
        reports.updateStatus(login, ReportStatus.FAILED)
        reports.moveToWorkflow(other, WorkflowStatus.RESOLVED)
    }

    private fun newProject() = projects.create("rep-" + UUID.randomUUID().toString().take(8)).project

    private fun issue(title: String, severity: Severity, description: String?, projectId: Long = project.id) =
        reports.createManual(CreateIssueRequest(projectId, title, description, severity)).id

    private fun call(request: MockHttpServletRequestBuilder) = client.perform(auth, request)

    private fun json(request: MockHttpServletRequestBuilder, body: String) =
        call(request.contentType(MediaType.APPLICATION_JSON).content(body))

    /** [query] is `name=value&...` with raw (unencoded) values. */
    private fun list(query: String) = call(
        query.split("&").fold(get("/internal/api/reports").param("projectId", project.id.toString())) { b, pair ->
            b.param(pair.substringBefore("="), pair.substringAfter("="))
        },
    )

    @Test
    fun `requires a session`() {
        mvc.perform(get("/internal/api/reports")).andExpect(status().isUnauthorized)
        mvc.perform(get("/internal/api/reports/$login")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `lists newest first with paging`() {
        list("size=2").andExpect(status().isOk)
            .andExpect(jsonPath("$.items[*].id").value(contains(other.toInt(), slow.toInt())))
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.size").value(2))
            .andExpect(jsonPath("$.total").value(3))
            .andExpect(jsonPath("$.items[0].project").value(project.name))
        list("size=2&page=1").andExpect(jsonPath("$.items[*].id").value(contains(login.toInt())))
    }

    @Test
    fun `filters by severity, status, workflow status and text`() {
        list("severity=HIGH").andExpect(jsonPath("$.items[*].id").value(contains(login.toInt())))
        list("status=FAILED").andExpect(jsonPath("$.items[*].id").value(contains(login.toInt())))
        list("workflowStatus=RESOLVED").andExpect(jsonPath("$.items[*].id").value(contains(other.toInt())))
        // title or description, case-insensitive
        list("q=crash").andExpect(jsonPath("$.items[*].id").value(containsInAnyOrder(login.toInt(), slow.toInt())))
        // LIKE wildcards are literal
        list("q=%").andExpect(jsonPath("$.items", hasSize<Any>(0)))
        list("q=r_thing").andExpect(jsonPath("$.items[*].id").value(contains(other.toInt())))
        list("q=#$slow").andExpect(jsonPath("$.items[*].id").value(contains(slow.toInt())))
        list("severity=LOW&workflowStatus=RESOLVED").andExpect(jsonPath("$.total").value(0))
    }

    @Test
    fun `filters by project`() {
        val elsewhere = newProject()
        val id = issue("Elsewhere", Severity.LOW, null, elsewhere.id)
        call(get("/internal/api/reports?projectId=${elsewhere.id}"))
            .andExpect(jsonPath("$.items[*].id").value(contains(id.toInt())))
    }

    @Test
    fun `sorts by allowed fields and rejects others`() {
        list("sort=title,asc").andExpect(status().isOk)
            .andExpect(jsonPath("$.items[*].title").value(contains("Login crash", "Other_thing", "Slow page")))
        list("sort=id,asc").andExpect(jsonPath("$.items[*].id").value(contains(login.toInt(), slow.toInt(), other.toInt())))
        list("sort=project,desc").andExpect(status().isOk)
        list("sort=description").andExpect(status().isBadRequest).andExpect(jsonPath("$.status").value(400))
        list("sort=nope,asc").andExpect(status().isBadRequest)
    }

    @Test
    fun `rejects unknown filter values`() {
        list("severity=HUGE").andExpect(status().isBadRequest)
    }

    @Test
    fun `board returns every workflow column`() {
        call(get("/internal/api/reports/board?projectId=${project.id}")).andExpect(status().isOk)
            .andExpect(jsonPath("$[*].status").value(contains("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED")))
            .andExpect(jsonPath("$[0].label").value("Open"))
            .andExpect(jsonPath("$[0].items[*].id").value(containsInAnyOrder(login.toInt(), slow.toInt())))
            .andExpect(jsonPath("$[2].items[*].id").value(contains(other.toInt())))
    }

    @Test
    fun `detail includes executions and answers 404 for unknown ids`() {
        call(get("/internal/api/reports/$login")).andExpect(status().isOk)
            .andExpect(jsonPath("$.report.id").value(login))
            .andExpect(jsonPath("$.report.title").value("Login crash"))
            .andExpect(jsonPath("$.report.project.id").value(project.id))
            .andExpect(jsonPath("$.executions", hasSize<Any>(0)))
        call(get("/internal/api/reports/999999999")).andExpect(status().isNotFound)
            .andExpect(jsonPath("$.status").value(404))
    }

    @Test
    fun `creates a manual issue`() {
        json(post("/internal/api/reports"), """{"projectId":${project.id},"title":"Typed in","severity":"CRITICAL"}""")
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.project").value(project.name))
            .andExpect(jsonPath("$.status").value("MANUAL"))
        list("severity=CRITICAL").andExpect(jsonPath("$.items[0].title").value("Typed in"))
            .andExpect(jsonPath("$.items[0].source").value("MANUAL"))
    }

    @Test
    fun `create validates input`() {
        json(post("/internal/api/reports"), """{"projectId":${project.id},"title":""}""")
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'title')]").exists())
        json(post("/internal/api/reports"), """{"title":"no project"}""").andExpect(status().isBadRequest)
        json(post("/internal/api/reports"), """{"projectId":999999999,"title":"x"}""").andExpect(status().isBadRequest)
    }

    @Test
    fun `changes workflow status`() {
        json(patch("/internal/api/reports/$slow/workflow"), """{"status":"IN_PROGRESS"}""").andExpect(status().isNoContent)
        assertEquals(WorkflowStatus.IN_PROGRESS, reports.detail(slow)!!.workflowStatus)
        json(patch("/internal/api/reports/$slow/workflow"), "{}").andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'status')]").exists())
        json(patch("/internal/api/reports/999999999/workflow"), """{"status":"CLOSED"}""").andExpect(status().isNotFound)
    }

    @Test
    fun `assigns to another project`() {
        val target = newProject()
        json(post("/internal/api/reports/$slow/assign"), """{"projectId":${target.id}}""").andExpect(status().isNoContent)
        assertEquals(target.id, reports.detail(slow)!!.project.id)
        json(post("/internal/api/reports/$slow/assign"), "{}").andExpect(status().isBadRequest)
        json(post("/internal/api/reports/$slow/assign"), """{"projectId":999999999}""").andExpect(status().isBadRequest)
        json(post("/internal/api/reports/999999999/assign"), """{"projectId":${target.id}}""").andExpect(status().isNotFound)
    }

    @Test
    fun `reruns the pipeline`() {
        call(post("/internal/api/reports/$login/rerun")).andExpect(status().isAccepted)
        call(post("/internal/api/reports/999999999/rerun")).andExpect(status().isNotFound)
    }

    @Test
    fun `deletes a report`() {
        call(delete("/internal/api/reports/$other")).andExpect(status().isNoContent)
        assertNull(reports.detail(other))
        call(get("/internal/api/reports/$other")).andExpect(status().isNotFound)
        call(delete("/internal/api/reports/$other")).andExpect(status().isNotFound)
    }

    @Test
    fun `mutations need the csrf token`() {
        mvc.perform(delete("/internal/api/reports/$other").session(auth.session)).andExpect(status().isForbidden)
    }
}
