package com.nominori.helpdesk.security.filter

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

/** The backend serves no web UI: paths outside the two APIs are refused, never redirected to a login page. */
@SpringBootTest
@AutoConfigureMockMvc
class FallbackChainTests(@Autowired val mvc: MockMvc) {

    @Test
    fun `anonymous requests outside the APIs answer 401 without a login redirect`() {
        listOf("/", "/login", "/reports", "/VAADIN/foo.js").forEach { path ->
            mvc.perform(get(path)).andExpect(status().isUnauthorized).andExpect(header().doesNotExist("Location"))
        }
    }

    @Test
    fun `signed-in users cannot reach other paths either`() {
        mvc.perform(get("/reports").with(user("op"))).andExpect(status().isForbidden)
    }

    @Test
    fun `api docs need a session`() {
        mvc.perform(get("/v3/api-docs/internal")).andExpect(status().isUnauthorized)
    }
}
