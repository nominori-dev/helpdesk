package com.nominori.helpdesk.web

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertTrue

/**
 * Writes the OpenAPI documents of both API groups to `build/openapi/` (ADR-0002). The frontend generates its typed
 * client from `build/openapi/internal.json` (`npm run api:generate` in frontend/), so run the backend tests first.
 */
@SpringBootTest(properties = ["springdoc.api-docs.enabled=true"])
@AutoConfigureMockMvc
class OpenApiExportTest(@Autowired val mvc: MockMvc) {
    private val json = JsonMapper()

    @Test
    fun `exports the public and internal api documents`() {
        val out = Path.of("build/openapi").also { Files.createDirectories(it) }
        for (group in listOf("internal", "public")) {
            val res = mvc.perform(get("/v3/api-docs/$group").with(user("openapi-export"))).andReturn().response
            val body = res.contentAsString
            check(res.status == 200) { "OpenAPI group '$group': HTTP ${res.status} ${res.errorMessage}" }
            val tree = json.readTree(body)
            assertTrue(tree.path("paths").size() > 0, "OpenAPI group '$group' has no paths: $body")
            Files.writeString(out.resolve("$group.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(tree))
        }
    }
}
