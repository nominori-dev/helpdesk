package com.nominori.helpdesk.pipeline.controller.internal

import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.web.InternalApiTestClient
import com.sun.net.httpserver.HttpServer
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.AfterEach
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** External HTTP goes to a local stub server only. */
@SpringBootTest
@AutoConfigureMockMvc
class PipelineStepControllerTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val connections: ConnectionService,
    @Autowired val pipeline: PipelineService,
) {
    private val client = InternalApiTestClient(mvc)
    private val auth by lazy { client.login() }
    private val mapper = JsonMapper()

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

    private val project by lazy { projects.create("steps-" + UUID.randomUUID().toString().take(8)).project }
    private val hook by lazy {
        connections.save(
            ConnectionSaveRequest(
                null, "hook-" + UUID.randomUUID().toString().take(8), ConnectionType.CUSTOM_HTTP, null,
                mapOf("url" to "http://127.0.0.1:${server.address.port}/hook"),
            )
        )
    }

    private fun call(request: MockHttpServletRequestBuilder) = client.perform(auth, request)

    private fun json(request: MockHttpServletRequestBuilder, body: String) =
        call(request.contentType(MediaType.APPLICATION_JSON).content(body))

    private fun stepBody(body: String = "{}", enabled: Boolean = true) =
        """{"type":"CUSTOM_HTTP","connectionId":${hook.id},"values":{"method":"POST","body":${mapper.writeValueAsString(body)}},
           "minSeverity":"HIGH","stopOnFailure":true,"enabled":$enabled}"""

    private fun createStep(): Long = mapper.readTree(
        json(post("/internal/api/projects/${project.id}/steps"), stepBody()).andExpect(status().isCreated)
            .andReturn().response.contentAsString,
    ).path("id").asLong()

    @Test
    fun `requires a session`() {
        mvc.perform(get("/internal/api/step-types")).andExpect(status().isUnauthorized)
        mvc.perform(get("/internal/api/projects/1/steps")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `lists step types with their fields`() {
        call(get("/internal/api/step-types")).andExpect(status().isOk)
            .andExpect(jsonPath("$[*].type").value(contains("GITHUB", "GITLAB", "CUSTOM_HTTP")))
            .andExpect(jsonPath("$[0].label").value("GitHub issue"))
            .andExpect(jsonPath("$[0].connectionType").value("GITHUB"))
            .andExpect(jsonPath("$[0].fields[*].name").value(hasItem("repo")))
    }

    @Test
    fun `creates, updates and lists steps`() {
        json(post("/internal/api/projects/${project.id}/steps"), stepBody("""{"t":"{{report.title}}"}"""))
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.projectId").value(project.id))
            .andExpect(jsonPath("$.type").value("CUSTOM_HTTP"))
            .andExpect(jsonPath("$.connectionName").value(hook.name))
            .andExpect(jsonPath("$.minSeverity").value("HIGH"))
            .andExpect(jsonPath("$.stopOnFailure").value(true))
        val id = pipeline.list(project.id).single().id

        json(put("/internal/api/steps/$id"), stepBody("""{"x":1}""", enabled = false)).andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.values.body").value("""{"x":1}"""))
            .andExpect(jsonPath("$.enabled").value(false))
            .andExpect(jsonPath("$.projectId").value(project.id))
        call(get("/internal/api/steps/$id")).andExpect(status().isOk)
            .andExpect(jsonPath("$.projectId").value(project.id))
            .andExpect(jsonPath("$.connectionName").value(hook.name))
        call(get("/internal/api/steps/999999999")).andExpect(status().isNotFound)

        call(get("/internal/api/projects/${project.id}/steps")).andExpect(status().isOk)
            .andExpect(jsonPath("$", hasSize<Any>(1)))
            .andExpect(jsonPath("$[0].values.body").value("""{"x":1}"""))
    }

    @Test
    fun `reorders, toggles and deletes steps`() {
        val first = createStep()
        val second = createStep()
        json(post("/internal/api/steps/$second/move"), """{"delta":-1}""").andExpect(status().isNoContent)
        assertEquals(listOf(second, first), pipeline.list(project.id).map { it.id })

        json(patch("/internal/api/steps/$first"), """{"enabled":false}""").andExpect(status().isNoContent)
        assertEquals(false, pipeline.list(project.id).single { it.id == first }.enabled)

        call(delete("/internal/api/steps/$second")).andExpect(status().isNoContent)
        assertEquals(listOf(first), pipeline.list(project.id).map { it.id })
        assertEquals(1, pipeline.list(project.id).single().sortOrder)
    }

    @Test
    fun `validates input`() {
        json(post("/internal/api/projects/${project.id}/steps"), """{"connectionId":${hook.id}}""")
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'type')]").exists())
        json(post("/internal/api/projects/${project.id}/steps"), """{"type":"NOPE","connectionId":1}""")
            .andExpect(status().isBadRequest)
        // a GitHub step cannot use a custom HTTP connection
        json(post("/internal/api/projects/${project.id}/steps"), """{"type":"GITHUB","connectionId":${hook.id},"values":{"repo":"a/b"}}""")
            .andExpect(status().isBadRequest)
        val id = createStep()
        json(post("/internal/api/steps/$id/move"), "{}").andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'delta')]").exists())
        json(patch("/internal/api/steps/$id"), "{}").andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'enabled')]").exists())
        json(post("/internal/api/steps/test"), """{"type":"CUSTOM_HTTP"}""").andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'projectId')]").exists())
    }

    @Test
    fun `unknown steps and projects answer 404`() {
        json(post("/internal/api/projects/999999999/steps"), stepBody()).andExpect(status().isNotFound)
        json(put("/internal/api/steps/999999999"), stepBody()).andExpect(status().isNotFound)
        call(delete("/internal/api/steps/999999999")).andExpect(status().isNotFound)
        json(post("/internal/api/steps/999999999/move"), """{"delta":1}""").andExpect(status().isNotFound)
        json(patch("/internal/api/steps/999999999"), """{"enabled":true}""").andExpect(status().isNotFound)
    }

    @Test
    fun `test runs one step against a sample report`() {
        json(
            post("/internal/api/steps/test"),
            """{"projectId":${project.id},"type":"CUSTOM_HTTP","connectionId":${hook.id},
               "values":{"method":"POST","body":"{\"t\":\"{{report.title}}\"}"}}""",
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.message").value("HTTP 200"))
        assertTrue(received.single().contains("[TEST] Sample report"), received.single())
        assertTrue(pipeline.list(project.id).isEmpty(), "test must not save the step")
    }

    @Test
    fun `failed test reports the problem`() {
        json(
            post("/internal/api/steps/test"),
            """{"projectId":${project.id},"type":"CUSTOM_HTTP","connectionId":${hook.id},"values":{"method":"DELETE","body":"{}"}}""",
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(false))
        assertTrue(received.isEmpty())
    }
}
