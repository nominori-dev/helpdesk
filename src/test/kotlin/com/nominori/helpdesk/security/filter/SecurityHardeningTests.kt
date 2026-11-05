package com.nominori.helpdesk.security.filter

import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.service.ReportService
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Each test uses its own remote address so the throttles of one test never affect another. */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityHardeningTests(
    @Autowired val mvc: MockMvc,
    @Autowired val projects: ProjectService,
    @Autowired val reports: ReportService,
    @Autowired val json: JsonMapper,
) {
    private fun api(addr: String, key: String?, body: String) = mvc.perform(
        post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON).content(body)
            .with { it.remoteAddr = addr; it }
            .apply { if (key != null) header("X-Api-Key", key) }
    )

    private fun newKey(): Pair<String, String> {
        val name = "hard-" + UUID.randomUUID().toString().take(8)
        return name to projects.create(name).apiKey
    }

    @Test
    fun `repeated bad api keys are throttled with 429`() {
        repeat(20) { api("10.1.0.1", "hd_wrong$it", """{"title":"x"}""").andExpect(status().isUnauthorized) }
        api("10.1.0.1", "hd_wrong", """{"title":"x"}""").andExpect(status().isTooManyRequests)
        val (_, key) = newKey()
        // a valid key from the blocked address is refused too; other addresses are unaffected
        api("10.1.0.1", key, """{"title":"x"}""").andExpect(status().isTooManyRequests)
        api("10.1.0.2", key, """{"title":"x"}""").andExpect(status().isAccepted)
    }

    @Test
    fun `repeated bad logins are throttled with 429`() {
        fun login(pw: String) = mvc.perform(
            post("/login").with(csrf()).param("username", "admin").param("password", pw)
                .with { it.remoteAddr = "10.2.0.1"; it }
        )
        repeat(5) { login("wrong-$it").andExpect(status().is3xxRedirection) }
        login("wrong-again").andExpect(status().isTooManyRequests)
        // the right password is refused as well while locked out
        login("test-password-123").andExpect(status().isTooManyRequests)
    }

    @Test
    fun `oversized body is rejected even without a content length`() {
        val (name, key) = newKey()
        val big = """{"projectName":"$name","title":"t","description":"${"a".repeat(600_000)}"}"""
        mvc.perform(
            post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON).header("X-Api-Key", key)
                .with { it.remoteAddr = "10.3.0.1"; it.setContent(big.toByteArray()); it }
        ).andExpect(status().is4xxClientError)
    }

    @Test
    fun `NUL bytes are stripped from stored text`() {
        val (name, key) = newKey()
        val res = api("10.4.0.1", key, """{"projectName":"$name","title":"a\u0000b","description":"x\u0000y"}""")
            .andExpect(status().isAccepted).andReturn().response.contentAsString
        val detail = reports.detail(json.readTree(res).path("id").asLong())!!
        assertEquals("ab", detail.title)
        assertEquals("xy", detail.description)
    }

    @Test
    fun `raw html in report text is escaped in the summary`() {
        val (name, key) = newKey()
        val res = api("10.5.0.1", key, """{"projectName":"$name","title":"<b>t</b>","description":"<details open><img src=x onerror=1>"}""")
            .andExpect(status().isAccepted).andExpect(jsonPath("$.id").exists()).andReturn().response.contentAsString
        val summary = reports.detail(json.readTree(res).path("id").asLong())!!.summaryMarkdown.orEmpty()
        assertFalse(summary.contains("<details"), summary)
        assertFalse(summary.contains("<img"), summary)
        assertTrue(summary.contains("&lt;details open>"), summary)
    }
}
