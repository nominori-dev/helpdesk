package com.nominori.helpdesk.connection.controller.internal

import com.nominori.helpdesk.connection.dto.ConnectionDto
import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.service.PipelineService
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
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** External systems are never contacted: test calls use configurations that fail or pass before any HTTP request. */
@SpringBootTest
@AutoConfigureMockMvc
class ConnectionControllerTests(
    @Autowired val mvc: MockMvc,
    @Autowired val connections: ConnectionService,
    @Autowired val users: UserService,
    @Autowired val projects: ProjectService,
    @Autowired val pipeline: PipelineService,
) {
    private val client = InternalApiTestClient(mvc)
    private val json = JsonMapper()
    private val base = "/internal/api/connections"

    private fun unique(prefix: String) = prefix + "-" + UUID.randomUUID().toString().take(8)

    private fun body(value: Any) = json.writeValueAsString(value)

    private fun ResultActions.body(): String = andReturn().response.contentAsString

    private fun github(token: String = "ghp_stored") = connections.save(
        ConnectionSaveRequest(null, unique("gh"), ConnectionType.GITHUB, null, mapOf("token" to token))
    )

    private fun customHttp(headers: String) = connections.save(
        ConnectionSaveRequest(
            null, unique("hook"), ConnectionType.CUSTOM_HTTP, null,
            mapOf("url" to "https://example.invalid/hook", "headers" to headers),
        )
    )

    private fun postJson(path: String, value: Any) = post(path).contentType(MediaType.APPLICATION_JSON).content(body(value))
    private fun putJson(path: String, value: Any) = put(path).contentType(MediaType.APPLICATION_JSON).content(body(value))

    @Test
    fun `requires a session`() {
        mvc.perform(get(base)).andExpect(status().isUnauthorized)
        mvc.perform(get("/internal/api/connection-types")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `is admin-only`() {
        val name = unique("user")
        users.create(name, "a-long-password-1", Role.USER)
        val auth = client.login(name, "a-long-password-1")
        val c = github()
        client.perform(auth, get("/internal/api/connection-types")).andExpect(status().isForbidden)
        client.perform(auth, get(base)).andExpect(status().isForbidden)
        client.perform(auth, get("$base/${c.id}")).andExpect(status().isForbidden)
        client.perform(auth, delete("$base/${c.id}")).andExpect(status().isForbidden)
        client.perform(auth, postJson("$base/test", mapOf("type" to "CUSTOM_HTTP"))).andExpect(status().isForbidden)
    }

    @Test
    fun `lists types with their field specs`() {
        client.perform(client.login(), get("/internal/api/connection-types"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value((ConnectionType.entries - ConnectionType.PLUGIN).size))
            .andExpect(jsonPath("$[?(@.type == 'GITHUB')].label").value("GitHub"))
            .andExpect(jsonPath("$[?(@.type == 'GITHUB')].fields[?(@.name == 'token')].secret").value(true))
            .andExpect(jsonPath("$[?(@.type == 'GITHUB')].fields[?(@.name == 'apiUrl')].default").value("https://api.github.com"))
    }

    @Test
    fun `crud round trip`() {
        val auth = client.login()
        val name = unique("gl")
        val created = client.perform(
            auth, postJson(base, mapOf(
                "name" to name, "type" to "GITLAB", "description" to "ops",
                "values" to mapOf("baseUrl" to "https://gitlab.example.com", "token" to "glpat-x"),
            )),
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.name").value(name))
            .andExpect(jsonPath("$.type").value("GITLAB"))
            .andExpect(jsonPath("$.summary").value("https://gitlab.example.com"))
            .andExpect(jsonPath("$.values.token").value(""))
            .body()
        val id = json.readValue(created, ConnectionDto::class.java).id

        client.perform(auth, get("$base/$id")).andExpect(status().isOk).andExpect(jsonPath("$.description").value("ops"))
        client.perform(auth, get(base).param("type", "GITLAB"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[?(@.id == $id)].name").value(name))
        client.perform(auth, get(base).param("type", "GITHUB"))
            .andExpect(jsonPath("$[?(@.id == $id)]").isEmpty)

        client.perform(auth, putJson("$base/$id", mapOf("name" to "$name-2", "values" to mapOf("baseUrl" to "https://gl.example.com"))))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.name").value("$name-2"))
            .andExpect(jsonPath("$.type").value("GITLAB"))
            .andExpect(jsonPath("$.summary").value("https://gl.example.com"))
        assertEquals("glpat-x", connections.resolve(id)["token"])

        client.perform(auth, delete("$base/$id")).andExpect(status().isNoContent)
        assertNull(connections.get(id))
        client.perform(auth, delete("$base/$id")).andExpect(status().isNotFound)
    }

    @Test
    fun `unknown ids answer 404`() {
        val auth = client.login()
        client.perform(auth, get("$base/999999")).andExpect(status().isNotFound)
        client.perform(auth, putJson("$base/999999", mapOf("name" to "x"))).andExpect(status().isNotFound)
        client.perform(auth, delete("$base/999999")).andExpect(status().isNotFound)
        client.perform(auth, postJson("$base/test", mapOf("id" to 999999, "type" to "CUSTOM_HTTP"))).andExpect(status().isNotFound)
    }

    @Test
    fun `invalid input answers 400`() {
        val auth = client.login()
        client.perform(auth, postJson(base, mapOf("name" to " ", "values" to emptyMap<String, String>())))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'name')]").exists())
            .andExpect(jsonPath("$.errors[?(@.field == 'type')]").exists())
        // service rules: required field missing, duplicate name
        client.perform(auth, postJson(base, mapOf("name" to unique("gh"), "type" to "GITHUB")))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.detail").value("Access token is required"))
        val existing = github()
        client.perform(auth, postJson(base, mapOf("name" to existing.name, "type" to "GITHUB", "values" to mapOf("token" to "t"))))
            .andExpect(status().isBadRequest)
        client.perform(auth, get(base).param("type", "NOPE")).andExpect(status().isBadRequest)
        client.perform(auth, postJson("$base/test", mapOf("values" to emptyMap<String, String>())))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[?(@.field == 'type')]").exists())
    }

    @Test
    fun `a connection used by a pipeline step cannot be deleted`() {
        val auth = client.login()
        val conn = github()
        val project = projects.create(unique("conn-api")).project
        val step = pipeline.save(StepSaveRequest(project.id, null, StepType.GITHUB, conn.id, mapOf("repo" to "o/r")))

        client.perform(auth, delete("$base/${conn.id}"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.detail").value("This connection is used by pipeline steps; change or remove those steps first"))

        pipeline.delete(step.id)
        client.perform(auth, delete("$base/${conn.id}")).andExpect(status().isNoContent)
    }

    @Test
    fun `test reports the outcome without contacting external systems`() {
        val auth = client.login()
        client.perform(auth, postJson("$base/test", mapOf("type" to "CUSTOM_HTTP", "values" to mapOf("url" to "https://example.invalid/x"))))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
        // rejected before any request is sent
        client.perform(auth, postJson("$base/test", mapOf("type" to "GITHUB", "values" to mapOf("token" to "t", "apiUrl" to "ftp://x"))))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("URL must be http(s)")))
        client.perform(auth, postJson("$base/test", mapOf("type" to "GITHUB", "values" to mapOf("token" to ""))))
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value("Access token is required"))

        // with an id, a blank secret falls back to the stored (here deliberately invalid) value
        val stored = customHttp("not a header line")
        val values = mapOf("url" to "https://example.invalid/hook", "headers" to "")
        client.perform(auth, postJson("$base/test", mapOf("id" to stored.id, "type" to "CUSTOM_HTTP", "values" to values)))
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Invalid header line")))
        client.perform(auth, postJson("$base/test", mapOf("type" to "CUSTOM_HTTP", "values" to values)))
            .andExpect(jsonPath("$.success").value(true))
    }

    @Test
    fun `a saved secret never appears in any response`() {
        val auth = client.login()
        val secret = "ghp_TOPSECRET_" + UUID.randomUUID()
        val bodies = mutableListOf<String>()
        val created = client.perform(
            auth, postJson(base, mapOf("name" to unique("gh"), "type" to "GITHUB", "values" to mapOf("token" to secret))),
        ).andExpect(status().isCreated).body().also(bodies::add)
        val c = json.readValue(created, ConnectionDto::class.java)

        bodies += client.perform(auth, get("$base/${c.id}")).andExpect(status().isOk).body()
        bodies += client.perform(auth, get(base)).andExpect(status().isOk).body()
        bodies += client.perform(auth, get(base).param("type", "GITHUB")).andExpect(status().isOk).body()
        bodies += client.perform(auth, putJson("$base/${c.id}", mapOf("name" to c.name, "values" to mapOf("token" to ""))))
            .andExpect(status().isOk).body()
        bodies += client.perform(
            auth, postJson("$base/test", mapOf("id" to c.id, "type" to "GITHUB", "values" to mapOf("token" to "", "apiUrl" to "ftp://x"))),
        ).andExpect(status().isOk).body()

        bodies.forEach { b ->
            assertFalse(b.contains(secret), "secret leaked in: $b")
            assertFalse(b.contains("enc:"), "encrypted secret leaked in: $b")
        }
        assertEquals(secret, connections.resolve(c.id)["token"], "blank secret on update keeps the stored one")
    }
}
