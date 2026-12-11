package com.nominori.helpdesk.security.controller.internal

import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApiTestClient
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
class MeControllerTests(@Autowired val mvc: MockMvc, @Autowired val users: UserService) {
    private val client = InternalApiTestClient(mvc)
    private val password = "a-long-password-1"

    /** A fresh USER account and its session, so tests never change the shared admin. */
    private fun newUser(): Pair<String, InternalApiTestClient.Auth> {
        val name = "me-" + UUID.randomUUID().toString().take(8)
        users.create(name, password, Role.USER)
        return name to client.login(name, password)
    }

    private fun json(b: MockHttpServletRequestBuilder, body: String) = b.contentType(MediaType.APPLICATION_JSON).content(body)

    @Test
    fun `me answers 401 without a session`() {
        mvc.perform(get("/internal/api/me")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `me returns profile, default preferences and empty ui settings`() {
        val (name, auth) = newUser()
        client.perform(auth, get("/internal/api/me"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").isNumber)
            .andExpect(jsonPath("$.username").value(name))
            .andExpect(jsonPath("$.role").value("USER"))
            .andExpect(jsonPath("$.preferences.colorScheme").value("SYSTEM"))
            .andExpect(jsonPath("$.preferences.palette").value("DEFAULT"))
            .andExpect(jsonPath("$.uiSettings").isMap)
            .andExpect(jsonPath("$.uiSettings").isEmpty)
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
    }

    @Test
    fun `preferences are patched partially`() {
        val (_, auth) = newUser()
        client.perform(auth, json(patch("/internal/api/me/preferences"), """{"colorScheme":"DARK"}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.colorScheme").value("DARK"))
            .andExpect(jsonPath("$.palette").value("DEFAULT"))
        client.perform(auth, json(patch("/internal/api/me/preferences"), """{"palette":"OCEAN"}"""))
            .andExpect(status().isOk)
        client.perform(auth, get("/internal/api/me"))
            .andExpect(jsonPath("$.preferences.colorScheme").value("DARK"))
            .andExpect(jsonPath("$.preferences.palette").value("OCEAN"))
    }

    @Test
    fun `unknown preference value is rejected`() {
        val (_, auth) = newUser()
        client.perform(auth, json(patch("/internal/api/me/preferences"), """{"palette":"NEON"}"""))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `ui settings are replaced and returned by me`() {
        val (_, auth) = newUser()
        client.perform(auth, json(put("/internal/api/me/ui-settings"), """{"theme":"dark","lists":{"pageSize":50}}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.theme").value("dark"))
        client.perform(auth, json(put("/internal/api/me/ui-settings"), """{"lists":{"pageSize":25}}"""))
            .andExpect(status().isOk)
        client.perform(auth, get("/internal/api/me"))
            .andExpect(jsonPath("$.uiSettings.lists.pageSize").value(25))
            .andExpect(jsonPath("$.uiSettings.theme").doesNotExist())
    }

    @Test
    fun `ui settings must be a json object`() {
        val (_, auth) = newUser()
        client.perform(auth, json(put("/internal/api/me/ui-settings"), """[1,2]""")).andExpect(status().isBadRequest)
        client.perform(auth, json(put("/internal/api/me/ui-settings"), "\"text\"")).andExpect(status().isBadRequest)
        client.perform(auth, json(put("/internal/api/me/ui-settings"), """{"broken":""")).andExpect(status().isBadRequest)
    }

    @Test
    fun `ui settings larger than 16 KB are rejected`() {
        val (_, auth) = newUser()
        val fits = "x".repeat(UserService.MAX_UI_SETTINGS_BYTES - 8) // {"k":""} adds 8 bytes
        client.perform(auth, json(put("/internal/api/me/ui-settings"), """{"k":"$fits"}""")).andExpect(status().isOk)
        client.perform(auth, json(put("/internal/api/me/ui-settings"), """{"k":"${fits}x"}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.status").value(400))
    }

    @Test
    fun `password change requires the current password`() {
        val (name, auth) = newUser()
        client.perform(auth, json(post("/internal/api/me/password"), """{"currentPassword":"wrong-password-x","newPassword":"another-password-2"}"""))
            .andExpect(status().isBadRequest)
        client.perform(auth, json(post("/internal/api/me/password"), """{"currentPassword":"$password","newPassword":"short"}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'newPassword')]").exists())
        client.perform(auth, json(post("/internal/api/me/password"), """{"currentPassword":"$password","newPassword":"another-password-2"}"""))
            .andExpect(status().isNoContent)
        client.login(name, "another-password-2")
    }
}
