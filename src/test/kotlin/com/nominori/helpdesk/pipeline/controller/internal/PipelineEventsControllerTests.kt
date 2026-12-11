package com.nominori.helpdesk.pipeline.controller.internal

import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.service.PipelineProgressBroadcaster
import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.web.InternalApi
import com.nominori.helpdesk.web.InternalApiTestClient
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.net.InetSocketAddress
import java.util.UUID
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
class PipelineEventsControllerTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val connections: ConnectionService,
    @Autowired val pipeline: PipelineService,
    @Autowired val reports: ReportService,
    @Autowired val broadcaster: PipelineProgressBroadcaster,
) {
    private val client = InternalApiTestClient(mvc)
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            ex.requestBody.readBytes()
            ex.sendResponseHeaders(200, 2)
            ex.responseBody.use { it.write("ok".toByteArray()) }
        }
        start()
    }

    @AfterEach
    fun stop() = server.stop(0)

    @Test
    fun `event stream requires a login`() {
        mvc.perform(get("${InternalApi.PREFIX}/pipeline/events")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `streams step and run events of a report without report text`() {
        val project = projects.create("sse-" + UUID.randomUUID().toString().take(8)).project
        val conn = connections.save(
            ConnectionSaveRequest(
                null, "s-" + UUID.randomUUID().toString().take(8), ConnectionType.CUSTOM_HTTP, null,
                mapOf("url" to "http://127.0.0.1:${server.address.port}/hook", "headers" to "Authorization: Bearer sse-secret"),
            )
        )
        pipeline.save(StepSaveRequest(project.id, null, StepType.CUSTOM_HTTP, conn.id, mapOf("method" to "POST", "body" to "{}")))

        val auth = client.login()
        val before = broadcaster.subscriberCount()
        val result = client.perform(
            auth, get("${InternalApi.PREFIX}/pipeline/events").accept(MediaType.TEXT_EVENT_STREAM),
        ).andExpect(status().isOk).andReturn()
        assertTrue(result.request.isAsyncStarted)
        assertTrue(broadcaster.subscriberCount() > before)

        val id = reports.accept(project, ReportRequest(projectName = project.name, title = "Secret title bob@corp.com")).id
        var body = ""
        repeat(100) {
            body = result.response.contentAsString
            if (body.contains("\"kind\":\"RUN_FINISHED\",\"reportId\":$id,")) return@repeat
            Thread.sleep(50)
        }
        assertTrue(body.contains("event:pipeline"), body)
        assertTrue(body.contains("\"kind\":\"STEP\",\"reportId\":$id,"), body)
        assertTrue(body.contains("\"stepStatus\":\"SUCCESS\""), body)
        assertTrue(body.contains("\"kind\":\"RUN_FINISHED\",\"reportId\":$id,\"reportStatus\":\"DONE\""), body)
        assertFalse(body.contains("Secret title") || body.contains("bob@corp.com") || body.contains("sse-secret"), body)
    }
}
