package com.nominori.helpdesk.layout

import com.nominori.helpdesk.layout.dto.LayoutSpec
import com.nominori.helpdesk.layout.dto.NavPosition
import com.nominori.helpdesk.layout.dto.PageId
import com.nominori.helpdesk.layout.dto.ShellSpec
import com.nominori.helpdesk.layout.service.LayoutService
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** ADR-0012: selecting and saving UI layouts. */
@SpringBootTest
@AutoConfigureMockMvc
class LayoutControllerTests(
    @Autowired val mvc: MockMvc,
    @Autowired val users: UserService,
    @Autowired val layouts: LayoutService,
) {
    private val json = JsonMapper()
    private val client = InternalApiTestClient(mvc)

    private fun newUser() = "layout-${UUID.randomUUID().toString().take(8)}".also { users.create(it, "test-password-123", Role.USER) }

    private fun send(auth: InternalApiTestClient.Auth, request: MockHttpServletRequestBuilder, status: Int, body: String? = null): JsonNode {
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body)
        val res = client.perform(auth, request).andReturn().response
        assertEquals(status, res.status, res.contentAsString)
        return json.readTree(res.contentAsString.ifEmpty { "null" })
    }

    @Test
    fun `a user saves, selects, changes and deletes a layout`() {
        val user = newUser()
        val auth = client.login(user, "test-password-123")
        val initial = send(auth, get("/internal/api/layouts"), 200)
        assertEquals("DEFAULT", initial.path("active").asString())
        assertTrue(initial.path("layouts").all { it.path("builtIn").asBoolean() })

        val id = send(auth, post("/internal/api/layouts"), 201, """{"name":" Mine\n","spec":{"shell":{"nav":"SIDE"},"pages":{"order":["BOARD"]}}}""").let {
            assertEquals("Mine", it.path("name").asString())
            assertEquals(PageId.entries.size, it.path("spec").path("pages").path("order").size(), "nothing can be left out")
            it.path("id").asString()
        }
        assertEquals(id, send(auth, put("/internal/api/layouts/active"), 200, """{"id":"$id"}""").path("active").asString())
        send(auth, put("/internal/api/layouts/$id"), 200, """{"name":"Renamed","spec":{"shell":{"nav":"RAIL"}}}""")
        assertEquals("Renamed", layouts.get(user, id).name)
        assertEquals(NavPosition.RAIL, layouts.get(user, id).spec.shell.nav)

        // another user neither sees nor changes it
        val other = client.login(newUser(), "test-password-123")
        send(other, put("/internal/api/layouts/active"), 404, """{"id":"$id"}""")
        send(other, delete("/internal/api/layouts/$id"), 404)

        assertEquals("DEFAULT", send(auth, delete("/internal/api/layouts/$id"), 200).path("active").asString())
    }

    @Test
    fun `invalid layouts and changes to built-in ones are rejected`() {
        val auth = client.login(newUser(), "test-password-123")
        send(auth, post("/internal/api/layouts"), 400, """{"name":"x","spec":{"shell":{"nav":"javascript:alert(1)"}}}""")
        send(auth, post("/internal/api/layouts"), 400, """{"name":"x","spec":{"reports":{"hidden":["TITLE"]}}}""")
        send(auth, post("/internal/api/layouts"), 400, """{"name":"","spec":{}}""")
        send(auth, post("/internal/api/layouts"), 400, """{"name":"x"}""")
        send(auth, put("/internal/api/layouts/DEFAULT"), 400, """{"name":"x","spec":{}}""")
        send(auth, delete("/internal/api/layouts/DEFAULT"), 400)
        send(auth, put("/internal/api/layouts/active"), 404, """{"id":"nope"}""")
    }

    @Test
    fun `saving other UI settings neither shows nor overwrites layouts`() {
        val user = newUser()
        val auth = client.login(user, "test-password-123")
        send(auth, put("/internal/api/me/ui-settings"), 200, """{"theme":"dark"}""")
        val id = layouts.create(user, "By an agent", null, LayoutSpec()).id
        layouts.select(user, id)

        val saved = send(auth, put("/internal/api/me/ui-settings"), 200, """{"theme":"light","layout":"DEFAULT","layouts":[]}""")
        assertEquals("""{"theme":"light"}""", saved.toString())
        assertEquals("""{"theme":"light"}""", send(auth, get("/internal/api/me"), 200).path("uiSettings").toString())
        assertEquals(id, layouts.list(user).active)
        assertEquals("By an agent", layouts.get(user, id).name)
    }

    @Test
    fun `the number of saved layouts is limited`() {
        val user = newUser()
        // the longest possible texts, to be sure that the limit fits the column (64 KB on MySQL)
        repeat(LayoutService.MAX_CUSTOM) { layouts.create(user, "я".repeat(60), "я".repeat(200), LayoutSpec(), "я".repeat(100)) }
        assertContains(assertFailsWith<IllegalStateException> { layouts.create(user, "one more", null, LayoutSpec()) }.message!!, "At most")
        val stored = json.writeValueAsString(users.managedUiSettings(user)).toByteArray().size
        assertTrue(stored + UserService.MAX_UI_SETTINGS_BYTES < 60_000, "$stored bytes")
    }

    @Test
    fun `simultaneous saves are all kept`() {
        val user = newUser()
        (1..6).map { n -> CompletableFuture.runAsync { layouts.create(user, "Layout $n", null, LayoutSpec(ShellSpec(NavPosition.SIDE))) } }.forEach { it.join() }
        assertEquals((1..6).map { "Layout $it" }, layouts.list(user).layouts.filter { !it.builtIn }.map { it.name }.sorted())
    }
}
