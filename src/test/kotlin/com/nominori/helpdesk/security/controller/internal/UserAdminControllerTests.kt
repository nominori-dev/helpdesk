package com.nominori.helpdesk.security.controller.internal

import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApiTestClient
import org.junit.jupiter.api.Assumptions.assumeTrue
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
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

@SpringBootTest
@AutoConfigureMockMvc
class UserAdminControllerTests(@Autowired val mvc: MockMvc, @Autowired val users: UserService) {
    private val client = InternalApiTestClient(mvc)
    private val password = "a-long-password-1"

    private fun name() = "ua-" + UUID.randomUUID().toString().take(8)
    private fun json(b: MockHttpServletRequestBuilder, body: String) = b.contentType(MediaType.APPLICATION_JSON).content(body)

    @Test
    fun `user endpoints answer 401 without a session`() {
        mvc.perform(get("/internal/api/users")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `user role gets 403 on every admin endpoint`() {
        val name = name()
        val id = users.create(name, password, Role.USER).id
        val auth = client.login(name, password)
        client.perform(auth, get("/internal/api/users")).andExpect(status().isForbidden)
        client.perform(auth, get("/internal/api/users/$id")).andExpect(status().isForbidden)
        client.perform(auth, json(post("/internal/api/users"), """{"username":"${name()}","password":"$password","role":"ADMIN"}"""))
            .andExpect(status().isForbidden)
        client.perform(auth, json(patch("/internal/api/users/$id"), """{"role":"ADMIN"}""")).andExpect(status().isForbidden)
        client.perform(auth, json(post("/internal/api/users/$id/password"), """{"password":"$password"}""")).andExpect(status().isForbidden)
        client.perform(auth, delete("/internal/api/users/$id")).andExpect(status().isForbidden)
        assertEquals(Role.USER, users.get(id).role)
    }

    @Test
    fun `admin creates, lists, updates, resets password and deletes a user`() {
        val auth = client.login()
        val name = name()
        val body = client.perform(auth, json(post("/internal/api/users"), """{"username":"$name","password":"$password","role":"USER"}"""))
            .andExpect(status().isCreated)
            .andExpect(header().exists("Location"))
            .andExpect(jsonPath("$.username").value(name))
            .andExpect(jsonPath("$.role").value("USER"))
            .andExpect(jsonPath("$.enabled").value(true))
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andReturn().response.contentAsString
        val id = JsonMapper().readTree(body).path("id").asLong()

        client.perform(auth, get("/internal/api/users"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[?(@.username == '$name')]").exists())

        client.perform(auth, json(patch("/internal/api/users/$id"), """{"enabled":false}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.enabled").value(false))
            .andExpect(jsonPath("$.role").value("USER"))
        client.perform(auth, json(patch("/internal/api/users/$id"), """{"role":"ADMIN","enabled":true}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.role").value("ADMIN"))
            .andExpect(jsonPath("$.enabled").value(true))

        client.perform(auth, json(post("/internal/api/users/$id/password"), """{"password":"brand-new-password-9"}"""))
            .andExpect(status().isNoContent)
        client.login(name, "brand-new-password-9")

        client.perform(auth, delete("/internal/api/users/$id")).andExpect(status().isNoContent)
        assertNull(users.findByUsername(name))
    }

    @Test
    fun `invalid input answers 400 with field errors`() {
        val auth = client.login()
        client.perform(auth, json(post("/internal/api/users"), """{"username":"","password":"short"}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'username')]").exists())
            .andExpect(jsonPath("$.errors[?(@.field == 'password')]").exists())
            .andExpect(jsonPath("$.errors[?(@.field == 'role')]").exists())
        client.perform(auth, json(post("/internal/api/users"), """{"username":"admin","password":"$password","role":"USER"}"""))
            .andExpect(status().isBadRequest)
        client.perform(auth, json(post("/internal/api/users"), """{"username":"${name()}","password":"$password","role":"ROOT"}"""))
            .andExpect(status().isBadRequest)
        val id = users.create(name(), password, Role.USER).id
        client.perform(auth, json(post("/internal/api/users/$id/password"), """{"password":"short"}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'password')]").exists())
    }

    @Test
    fun `unknown user id answers 404`() {
        val auth = client.login()
        client.perform(auth, get("/internal/api/users/999999")).andExpect(status().isNotFound)
        client.perform(auth, json(patch("/internal/api/users/999999"), """{"enabled":false}""")).andExpect(status().isNotFound)
        client.perform(auth, json(post("/internal/api/users/999999/password"), """{"password":"$password"}""")).andExpect(status().isNotFound)
        client.perform(auth, delete("/internal/api/users/999999")).andExpect(status().isNotFound)
    }

    @Test
    fun `last active admin cannot be demoted or deleted`() {
        val auth = client.login()
        val admins = users.list().filter { it.role == Role.ADMIN && it.enabled }
        // the shared test context may hold admins created elsewhere; the rule only applies to the last one
        assumeTrue(admins.size == 1)
        val id = admins.single().id
        client.perform(auth, json(patch("/internal/api/users/$id"), """{"role":"USER"}""")).andExpect(status().isBadRequest)
        client.perform(auth, delete("/internal/api/users/$id")).andExpect(status().isBadRequest)
        assertEquals(Role.ADMIN, users.get(id).role)
    }
}
