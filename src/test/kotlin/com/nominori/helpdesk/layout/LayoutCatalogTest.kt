package com.nominori.helpdesk.layout

import com.nominori.helpdesk.layout.dto.*
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** ADR-0012: a layout is a choice from closed lists, and nothing can be removed from it. */
class LayoutCatalogTest {
    private val json = JsonMapper()
    private fun merge(patch: String, base: LayoutSpec = LayoutSpec()) = LayoutCatalog.merge(base, json.readTree(patch))
    private fun rejects(patch: String, message: String) =
        assertContains(assertFailsWith<IllegalArgumentException>(patch) { merge(patch) }.message!!, message)

    @Test
    fun `an empty change keeps everything`() {
        assertEquals(LayoutSpec(), merge("{}"))
        val base = LayoutSpec(shell = ShellSpec(nav = NavPosition.RAIL))
        assertEquals(base, merge("""{"board":{}}""", base))
    }

    @Test
    fun `a change touches only its fields, and items left out of an order stay`() {
        val spec = merge("""{"shell":{"nav":"SIDE"},"pages":{"order":["BOARD"],"hidden":["USERS"]}}""")
        assertEquals(NavPosition.SIDE, spec.shell.nav)
        assertEquals(ContentWidth.NORMAL, spec.shell.width)
        assertEquals(listOf(PageId.BOARD) + (PageId.entries - PageId.BOARD), spec.pages.order)
        assertEquals(listOf(PageId.USERS), spec.pages.hidden)
    }

    @Test
    fun `anything outside the closed lists is rejected with what is allowed`() {
        rejects("""{"shell":{"nav":"<script>alert(1)</script>"}}""", "shell.nav must be one of TOP, SIDE, RAIL")
        rejects("""{"shell":{"css":"body{}"}}""", "Allowed: nav")
        rejects("""{"script":"alert(1)"}""", "layout has unknown fields: script")
        rejects("""{"reports":{"order":["TITLE","EVIL"]}}""", "reports.order can only contain")
        rejects("""{"reports":{"order":"TITLE"}}""", "must be a list")
        rejects("""{"shell":[]}""", "shell must be an object")
        rejects("[]", "layout must be an object")
    }

    @Test
    fun `not everything can be hidden`() {
        rejects("""{"reports":{"hidden":["TITLE"]}}""", "reports.hidden cannot contain TITLE")
        rejects("""{"pages":{"hidden":[${PageId.entries.joinToString { "\"$it\"" }}]}}""", "at least one stays visible")
        assertEquals(CardField.entries, merge("""{"board":{"hiddenFields":[${CardField.entries.joinToString { "\"$it\"" }}]}}""").board.hiddenFields)
    }

    @Test
    fun `stored layouts of another version are read as far as possible`() {
        val spec = LayoutCatalog.read(
            json.readTree("""{"shell":{"nav":"HOLOGRAM","width":"FULL","gone":1},"pages":{"order":["OLD","BOARD"],"hidden":"x"},"later":{}}"""),
        )
        assertEquals(LayoutSpec(ShellSpec(width = ContentWidth.FULL), PagesSpec(listOf(PageId.BOARD) + (PageId.entries - PageId.BOARD))), spec)
        assertEquals(LayoutSpec(), LayoutCatalog.read(json.readTree("null")))
    }

    @Test
    fun `the schema describes exactly the fields of a layout`() {
        val schema = json.valueToTree<tools.jackson.databind.JsonNode>(LayoutCatalog.jsonSchema()).path("properties")
        val spec = LayoutCatalog.toJson(LayoutSpec())
        assertEquals(spec.propertyNames().toSet(), schema.propertyNames().toSet())
        for (section in spec.propertyNames()) {
            assertEquals(spec.path(section).propertyNames().toSet(), schema.path(section).path("properties").propertyNames().toSet(), section)
        }
    }
}
