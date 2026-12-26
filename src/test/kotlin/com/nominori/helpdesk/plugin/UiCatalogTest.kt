package com.nominori.helpdesk.plugin

import com.nominori.helpdesk.plugin.ui.UiCatalog
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UiCatalogTest {
    private val json = JsonMapper()
    private fun validate(view: String) = UiCatalog.validate(json.readTree(view))
    private fun rejected(view: String): String = assertFailsWith<IllegalArgumentException> { validate(view) }.message!!
    private fun stack(child: String) = """{"type":"Stack","children":[$child]}"""

    /** The committed description feeds the generated types of the frontend and the SDK; CI fails when it is out of date. */
    @Test
    fun `exports the catalog`() {
        val file = Path.of("docs/reference/plugin-ui.json")
        Files.writeString(file, json.writerWithDefaultPrettyPrinter().writeValueAsString(UiCatalog.describe()) + "\n")
    }

    @Test
    fun `keeps a valid view as it is`() {
        val view = """{"type":"Stack","gap":"small","children":[
            {"type":"Card","title":"Status","children":[{"type":"Badge","text":"Open","tone":"success"}]},
            {"type":"Table","columns":[{"label":"Key"},{"label":"Votes","align":"right"}],"rows":[{"cells":["A-1","3"],"href":"https://example.com/A-1"}]},
            {"type":"Progress","value":42.5},
            {"type":"Form","action":"save","children":[{"type":"TextField","name":"note","label":"Note","required":true}]},
            {"type":"Button","label":"Sync","action":"sync","values":{"id":"7"}}]}"""
        assertEquals(json.readTree(view), json.valueToTree(validate(view)))
    }

    @Test
    fun `rejects everything outside the catalog`() {
        assertContains(rejected("""{"type":"Html","html":"<b>"}"""), "view has unknown type 'Html'")
        assertContains(rejected("null"), "view must be a component")
        assertContains(rejected(stack("""{"type":"Text","text":"a","className":"x"}""")), "view.children[0] (Text) has no property 'className'")
        assertContains(rejected(stack("""{"type":"Text","text":"a","tone":"#f00"}""")), "tone must be one of default, muted")
        assertContains(rejected(stack("""{"type":"Text"}""")), "needs text")
        assertContains(rejected(stack("""{"type":"Text","text":5}""")), "must be a text")
        assertContains(rejected(stack("""{"type":"Heading","text":"${"a".repeat(121)}"}""")), "longer than 120")
        assertContains(rejected(stack("""{"type":"Link","text":"a","href":"javascript:alert(1)"}""")), "http(s) URL")
        assertContains(rejected(stack("""{"type":"Link","text":"a"}""")), "needs href or reportId")
        assertContains(rejected(stack("""{"type":"Progress","value":101}""")), "between 0 and 100")
        assertContains(rejected(stack("""{"type":"Table","columns":[{"label":"A"}],"rows":[{"cells":["1","2"]}]}""")), "one per column")
        assertContains(rejected(stack("""{"type":"TextField","name":"a","label":"A"}""")), "cannot be a TextField here")
        assertContains(rejected("""{"type":"Card","children":[{"type":"Card","children":[]}]}"""), "cannot be a Card here")
        assertContains(rejected("""{"type":"Card","children":[{"type":"Stack","children":[{"type":"Card","children":[]}]}]}"""), "Card")
    }

    @Test
    fun `limits the size of a view`() {
        assertContains(rejected(stack(List(UiCatalog.MAX_NODES) { """{"type":"Divider"}""" }.joinToString(","))), "more than")
        assertContains(rejected("""{"type":"Stack","children":[""".repeat(9) + "]}".repeat(9)), "nested deeper")
    }
}
