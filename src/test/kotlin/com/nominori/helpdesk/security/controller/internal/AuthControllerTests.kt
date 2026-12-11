package com.nominori.helpdesk.security.controller.internal

import com.nominori.helpdesk.web.InternalApiTestClient
import jakarta.servlet.http.Cookie
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper

/** Each test uses its own remote address so login throttling of one test never affects another. */
@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTests(@Autowired val mvc: MockMvc) {
    private val json = JsonMapper()

    private fun token(): String = json.readTree(
        mvc.perform(get("/internal/api/auth/csrf")).andReturn().response.contentAsString,
    ).path("token").asString()

    private fun login(addr: String, body: String, withCsrf: Boolean = true) = mvc.perform(
        post("/internal/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body)
            .with { it.remoteAddr = addr; it }
            .apply { if (withCsrf) token().let { cookie(Cookie("XSRF-TOKEN", it)).header("X-XSRF-TOKEN", it) } }
    )

    @Test
    fun `internal api answers 401 without a session`() {
        mvc.perform(get("/internal/api/anything")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `csrf endpoint hands out a token and sets the cookie`() {
        mvc.perform(get("/internal/api/auth/csrf"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
            .andExpect(jsonPath("$.token").isNotEmpty)
            .andExpect(cookie().exists("XSRF-TOKEN"))
    }

    @Test
    fun `login requires a csrf token`() {
        login("10.20.0.1", """{"username":"admin","password":"test-password-123"}""", withCsrf = false)
            .andExpect(status().isForbidden)
    }

    @Test
    fun `wrong password answers 401 problem detail`() {
        login("10.20.0.2", """{"username":"admin","password":"nope"}""")
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.status").value(401))
    }

    @Test
    fun `blank fields answer 400 with field errors`() {
        login("10.20.0.3", """{"username":"","password":""}""")
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'username')]").exists())
    }

    @Test
    fun `repeated bad logins are throttled`() {
        repeat(5) { login("10.20.0.4", """{"username":"admin","password":"bad$it"}""").andExpect(status().isUnauthorized) }
        login("10.20.0.4", """{"username":"admin","password":"test-password-123"}""")
            .andExpect(status().isTooManyRequests)
    }

    @Test
    fun `login opens a session that authenticates later calls until logout`() {
        val client = InternalApiTestClient(mvc)
        val auth = client.login()

        // authenticated: an unknown path is a 404 problem, not a 401
        client.perform(auth, get("/internal/api/anything"))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.status").value(404))

        client.perform(auth, post("/internal/api/auth/logout")).andExpect(status().isNoContent)
        mvc.perform(get("/internal/api/anything").session(auth.session)).andExpect(status().isUnauthorized)
    }
}
