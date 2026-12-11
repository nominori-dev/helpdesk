package com.nominori.helpdesk.project.controller.internal

import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApiTestClient
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@SpringBootTest
@AutoConfigureMockMvc
class ProjectControllerTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val users: UserService,
) {
    private val client = InternalApiTestClient(mvc)
    private val json = JsonMapper()
    private val base = "/internal/api/projects"

    private fun unique(prefix: String) = prefix + "-" + UUID.randomUUID().toString().take(8)

    private fun userAuth(): InternalApiTestClient.Auth {
        val name = unique("user")
        users.create(name, "a-long-password-1", Role.USER)
        return client.login(name, "a-long-password-1")
    }

    private fun createJson(name: String) = post(base).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(mapOf("name" to name)))

    @Test
    fun `requires a session`() {
        mvc.perform(get(base)).andExpect(status().isUnauthorized)
    }

    @Test
    fun `lists and gets projects without key hashes`() {
        val auth = client.login()
        val p = projects.create(unique("list")).project
        val body = client.perform(auth, get(base))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[?(@.id == ${p.id})].name").value(p.name))
            .andReturn().response.contentAsString
        assertFalse(body.contains("apiKey", ignoreCase = true))

        client.perform(auth, get("$base/${p.id}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.name").value(p.name))
            .andExpect(jsonPath("$.isDefault").value(false))
        client.perform(auth, get("$base/999999")).andExpect(status().isNotFound)
    }

    @Test
    fun `create returns the api key once and it authenticates`() {
        val auth = client.login()
        val name = unique("new")
        val body = client.perform(auth, createJson(name))
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.project.name").value(name))
            .andExpect(jsonPath("$.apiKey").isNotEmpty)
            .andReturn().response.contentAsString
        val key = json.readTree(body).path("apiKey").asString()
        assertEquals(name, projects.findByApiKey(key)?.name)

        client.perform(auth, createJson(name)).andExpect(status().isBadRequest)
    }

    @Test
    fun `create validates the name`() {
        val auth = client.login()
        client.perform(auth, createJson("  "))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'name')]").exists())
        client.perform(auth, post(base).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `rotating the key invalidates the old one`() {
        val auth = client.login()
        val issued = projects.create(unique("rotate"))
        val body = client.perform(auth, post("$base/${issued.project.id}/api-key"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.project.id").value(issued.project.id))
            .andReturn().response.contentAsString
        val newKey = json.readTree(body).path("apiKey").asString()
        assertNull(projects.findByApiKey(issued.apiKey))
        assertEquals(issued.project.id, projects.findByApiKey(newKey)?.id)

        client.perform(auth, post("$base/999999/api-key")).andExpect(status().isNotFound)
    }

    @Test
    fun `delete removes a project but never the default one`() {
        val auth = client.login()
        val p = projects.create(unique("del")).project
        client.perform(auth, delete("$base/${p.id}")).andExpect(status().isNoContent)
        assertNull(projects.get(p.id))
        client.perform(auth, delete("$base/${p.id}")).andExpect(status().isNotFound)

        client.perform(auth, delete("$base/${projects.default().id}"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.detail").value("Default project cannot be deleted"))
    }

    @Test
    fun `operators can read but only admins can change projects`() {
        val auth = userAuth()
        val p = projects.create(unique("ro")).project
        client.perform(auth, get(base)).andExpect(status().isOk)
        client.perform(auth, get("$base/${p.id}")).andExpect(status().isOk)
        client.perform(auth, createJson(unique("nope"))).andExpect(status().isForbidden)
        client.perform(auth, post("$base/${p.id}/api-key")).andExpect(status().isForbidden)
        client.perform(auth, delete("$base/${p.id}")).andExpect(status().isForbidden)
    }
}
