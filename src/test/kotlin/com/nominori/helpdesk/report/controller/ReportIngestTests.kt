package com.nominori.helpdesk.report.controller

import com.nominori.helpdesk.project.service.ProjectService
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
class ReportIngestTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
) {
    private fun send(key: String?, body: String) = mvc.perform(
        post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON).content(body)
            .apply { if (key != null) header("X-Api-Key", key) }
    )

    private fun newProject(): Pair<String, String> {
        val name = "proj-" + UUID.randomUUID().toString().take(8)
        return name to projects.create(name).apiKey
    }

    @Test
    fun `missing or wrong key is 401`() {
        send(null, """{"title":"x"}""").andExpect(status().isUnauthorized)
        send("hd_wrong", """{"title":"x"}""").andExpect(status().isUnauthorized)
    }

    @Test
    fun `report with matching project name lands in that project`() {
        val (name, key) = newProject()
        send(key, """{"projectName":"$name","title":"Crash on save","severity":"HIGH"}""")
            .andExpect(status().isAccepted)
            .andExpect(jsonPath("$.project").value(name))
            .andExpect(jsonPath("$.status").value("NEW"))
    }

    @Test
    fun `unknown or mismatched project name goes to Default for manual handling`() {
        val (_, key) = newProject()
        send(key, """{"projectName":"legacy-name","title":"Old binary"}""")
            .andExpect(status().isAccepted)
            .andExpect(jsonPath("$.project").value("Default"))
            .andExpect(jsonPath("$.status").value("MANUAL"))
    }

    @Test
    fun `blank title is rejected`() {
        val (name, key) = newProject()
        send(key, """{"projectName":"$name","title":" "}""").andExpect(status().isBadRequest)
    }

    @Test
    fun `error dispatch is not redirected to the login form`() {
        // API validation errors are forwarded to /error; it must stay reachable or clients get a 302 to /login.
        mvc.perform(get("/error")).andExpect { r ->
            check(r.response.status != 302) { "/error redirected to ${r.response.getHeader("Location")}" }
        }
    }
}
