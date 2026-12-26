package com.nominori.helpdesk.plugin.ui

import com.nominori.helpdesk.plugin.dto.isHttpUrl
import tools.jackson.databind.JsonNode

/**
 * The component library of plugins (ADR-0013): every component with its properties and what it may contain.
 *
 * A plugin describes its UI as a tree of these components, in JSON. [validate] checks every tree before it reaches a
 * browser, so the frontend only ever renders known components with values from closed lists: no markup, class names,
 * colours, sizes or scripts. [describe] is written to `docs/reference/plugin-ui.json`, from which the TypeScript types
 * of the frontend, the plugin SDK and the reference page are generated.
 */
object UiCatalog {
    const val MAX_DEPTH = 8
    const val MAX_NODES = 400

    private sealed class Prop(val description: String, val required: Boolean)
    private class Text(val max: Int, description: String, required: Boolean = false) : Prop(description, required)
    private class Choice(val values: List<String>, description: String) : Prop(description, false)
    private class Number(val min: Long, val max: Long, description: String, required: Boolean = false) : Prop(description, required)
    private class Flag(description: String) : Prop(description, false)
    private class Url(description: String) : Prop(description, false)

    /** A name the plugin gets back: of an action or of a form field. */
    private class Name(description: String) : Prop(description, true)
    private class TextList(val maxItems: Int, val max: Int, description: String) : Prop(description, true)
    private class TextMap(description: String) : Prop(description, false)
    private class Items(val maxItems: Int, val fields: Map<String, Prop>, description: String) : Prop(description, true)

    /** [children]: component names it may contain; null when it has none. */
    private class Component(val description: String, val props: Map<String, Prop>, val children: Set<String>? = null)

    private val tones = listOf("default", "info", "success", "warning", "danger")
    private fun tone(description: String) = Choice(tones, description)
    private val href = "href" to Url("Opens this http(s) address in a new tab")
    private val reportId = "reportId" to Number(1, 9_000_000_000_000_000, "Opens this report in Helpdesk")
    private val gap = "gap" to Choice(listOf("medium", "small", "large"), "Space between the children")

    private val content = setOf(
        "Text", "Heading", "Markdown", "Code", "Badge", "Link", "KeyValue", "Stat", "Table", "List", "Progress", "BarChart",
        "Callout", "EmptyState", "Divider", "Button",
    )
    private val fields = setOf("TextField", "SelectField", "SwitchField")
    private val boxes = setOf("Stack", "Row", "Grid")

    private val components: Map<String, Component> = linkedMapOf(
        "Stack" to Component("Children below each other.", mapOf(gap), content + boxes + "Card" + "Form"),
        "Row" to Component("Small children beside each other, such as badges and buttons. Wraps when there is no room.", mapOf("gap" to Choice(listOf("small", "medium", "large"), "Space between the children")), setOf("Text", "Badge", "Link", "Button")),
        "Grid" to Component(
            "Children in equal columns; fewer columns where there is no room.",
            mapOf("columns" to Choice(listOf("2", "3", "4"), "Most columns to use"), gap), content + "Card" + "Stack",
        ),
        "Card" to Component("A framed group. Cards cannot contain cards.", mapOf("title" to Text(80, "Title of the card")), content + "Stack" + "Row" + "Grid" + "Form"),
        "Divider" to Component("A thin line between groups.", emptyMap()),

        "Heading" to Component("Title of a group.", mapOf("text" to Text(120, "The title", required = true))),
        "Text" to Component(
            "A paragraph. Line breaks are kept.",
            mapOf(
                "text" to Text(5_000, "The text", required = true),
                "tone" to Choice(listOf("default", "muted", "success", "warning", "danger"), "Colour with a meaning"),
                "size" to Choice(listOf("medium", "small"), "Text size"),
            ),
        ),
        "Markdown" to Component("Formatted text: headings, lists, links, tables and code. HTML and images are not shown.", mapOf("text" to Text(50_000, "Markdown", required = true))),
        "Code" to Component("Preformatted text such as a log.", mapOf("text" to Text(50_000, "The text", required = true))),
        "Badge" to Component("A short status.", mapOf("text" to Text(40, "The status", required = true), "tone" to tone("Colour with a meaning"))),
        "Link" to Component("A link to a website or to a report. Needs `href` or `reportId`.", mapOf("text" to Text(200, "The link's text", required = true), href, reportId)),
        "KeyValue" to Component(
            "Names with their values.",
            mapOf("items" to Items(50, mapOf("label" to Text(80, "Name", required = true), "value" to Text(500, "Value", required = true), href, reportId), "The pairs")),
        ),
        "Stat" to Component(
            "One important number.",
            mapOf(
                "label" to Text(60, "What it counts", required = true), "value" to Text(30, "The number, formatted", required = true),
                "hint" to Text(120, "Small text below it"), "tone" to tone("Colour with a meaning"),
            ),
        ),
        "Table" to Component(
            "Rows and columns. Scrolls sideways when there is no room.",
            mapOf(
                "columns" to Items(8, mapOf("label" to Text(60, "Header", required = true), "align" to Choice(listOf("left", "right"), "Alignment; numbers go right")), "The columns"),
                "rows" to Items(100, mapOf("cells" to TextList(8, 500, "One text per column"), href, reportId), "The rows; a row with a link can be opened"),
            ),
        ),
        "List" to Component(
            "Items below each other, each with an optional second line, status and link.",
            mapOf(
                "items" to Items(
                    100,
                    mapOf(
                        "title" to Text(200, "First line", required = true), "description" to Text(500, "Second line"),
                        "badge" to Text(40, "Status at the end"), "tone" to tone("Colour of the status"), href, reportId,
                    ),
                    "The items",
                ),
            ),
        ),
        "Progress" to Component("A progress bar.", mapOf("value" to Number(0, 100, "Percent", required = true), "label" to Text(120, "Text above it"))),
        "BarChart" to Component(
            "Horizontal bars to compare a few numbers.",
            mapOf("items" to Items(20, mapOf("label" to Text(80, "Name", required = true), "value" to Number(0, 1_000_000_000_000, "Length of the bar", required = true)), "The bars")),
        ),
        "Callout" to Component(
            "A framed message.",
            mapOf("text" to Text(1_000, "The message", required = true), "title" to Text(120, "Title"), "tone" to tone("Colour with a meaning")),
        ),
        "EmptyState" to Component("Shown instead of content when there is none.", mapOf("title" to Text(120, "What is missing", required = true), "description" to Text(300, "What to do about it"))),

        "Button" to Component(
            "Calls the plugin with `action`.",
            mapOf(
                "label" to Text(40, "The button's text", required = true),
                "action" to Name("Sent to the plugin when pressed"),
                "values" to TextMap("Sent to the plugin with the action"),
                "variant" to Choice(listOf("secondary", "primary", "danger"), "Importance. `danger` always asks for confirmation."),
                "confirm" to Text(300, "Question to confirm before the plugin is called"),
            ),
        ),
        "Form" to Component(
            "Fields with a submit button, which calls the plugin with `action` and the values by field name.",
            mapOf("action" to Name("Sent to the plugin when submitted"), "submitLabel" to Text(40, "Text of the submit button")),
            fields + setOf("Text", "Divider"),
        ),
        "TextField" to Component(
            "Text input, only inside a form. There is no password field: secrets belong into connections.",
            mapOf(
                "name" to Name("Name of the value"), "label" to Text(80, "Label", required = true), "value" to Text(5_000, "Initial value"),
                "placeholder" to Text(200, "Example shown while empty"), "hint" to Text(200, "Help below the field"),
                "required" to Flag("Cannot be left empty"), "multiline" to Flag("Several lines"),
            ),
        ),
        "SelectField" to Component(
            "Choice of one option, only inside a form.",
            mapOf(
                "name" to Name("Name of the value"), "label" to Text(80, "Label", required = true), "value" to Text(200, "Initially chosen option"),
                "hint" to Text(200, "Help below the field"), "required" to Flag("An option must be chosen"),
                "options" to Items(100, mapOf("value" to Text(200, "Sent to the plugin", required = true), "label" to Text(120, "Shown to the user", required = true)), "The options"),
            ),
        ),
        "SwitchField" to Component(
            "On or off, only inside a form. Its value is `true` or `false`.",
            mapOf("name" to Name("Name of the value"), "label" to Text(80, "Label", required = true), "hint" to Text(200, "Help below the field"), "value" to Flag("Initially on")),
        ),
    )

    private val root = content + boxes + "Card" + "Form"
    private val namePattern = Regex("[A-Za-z][A-Za-z0-9_.-]{0,60}")

    /**
     * The tree with only known properties. Throws [IllegalArgumentException] with the path of the first problem, e.g.
     * `view.children[2].tone must be one of …`.
     */
    fun validate(view: JsonNode): Map<String, Any> = Validation().node(view, "view", root, 1)

    private class Validation {
        private var nodes = 0

        fun node(node: JsonNode, path: String, allowed: Set<String>, depth: Int, inCard: Boolean = false): Map<String, Any> {
            require(node.isObject) { "$path must be a component" }
            require(++nodes <= MAX_NODES) { "The view has more than $MAX_NODES components" }
            require(depth <= MAX_DEPTH) { "$path is nested deeper than $MAX_DEPTH levels" }
            val type = node.path("type").takeIf { it.isString }?.asString().orEmpty()
            val component = requireNotNull(components[type]) { "$path has unknown type '${type.take(40)}'" }
            if (type == "Card") require(!inCard) { "$path cannot be a Card here: cards cannot contain cards" }
            require(type in allowed) { "$path cannot be a $type here; allowed: ${allowed.joinToString()}" }
            val known = component.props.keys + "type" + if (component.children != null) setOf("children") else emptySet()
            val out = linkedMapOf<String, Any>("type" to type)
            out += props(node, "$path ($type)", component.props, known)
            check(type, out, path)
            if (component.children != null) {
                val children = node.path("children")
                require(children.isArray) { "$path.children must be a list" }
                out["children"] = children.values().mapIndexed { i, child -> node(child, "$path.children[$i]", component.children, depth + 1, inCard || type == "Card") }
            }
            return out
        }

        /** Rules between properties. */
        private fun check(type: String, props: Map<String, Any>, path: String) {
            when (type) {
                "Link" -> require("href" in props || "reportId" in props) { "$path needs href or reportId" }
                "Table" -> {
                    val columns = (props["columns"] as List<*>).size
                    (props["rows"] as List<*>).forEachIndexed { i, row ->
                        require(((row as Map<*, *>)["cells"] as List<*>).size == columns) { "$path.rows[$i].cells must have $columns texts, one per column" }
                    }
                }
            }
        }

        private fun props(node: JsonNode, path: String, props: Map<String, Prop>, known: Set<String> = props.keys): Map<String, Any> {
            require(node.isObject) { "$path must be an object" }
            node.propertyNames().firstOrNull { it !in known }?.let { throw IllegalArgumentException("$path has no property '${it.take(40)}'; allowed: ${known.joinToString()}") }
            val out = linkedMapOf<String, Any>()
            for ((name, prop) in props) {
                val value = node.path(name)
                if (value.isMissingNode || value.isNull) {
                    require(!prop.required) { "$path needs $name" }
                } else {
                    out[name] = value(prop, value, "$path.$name")
                }
            }
            return out
        }

        private fun value(prop: Prop, value: JsonNode, path: String): Any = when (prop) {
            is Text -> text(value, path, prop.max)
            is Choice -> text(value, path, 40).also { require(it in prop.values) { "$path must be one of ${prop.values.joinToString()}" } }
            is Number -> {
                require(value.isNumber && value.asDouble() >= prop.min && value.asDouble() <= prop.max) { "$path must be a number between ${prop.min} and ${prop.max}" }
                if (value.isIntegralNumber) value.asLong() else value.asDouble()
            }
            is Flag -> { require(value.isBoolean) { "$path must be true or false" }; value.asBoolean() }
            is Url -> text(value, path, 500).also { require(isHttpUrl(it)) { "$path must be an http(s) URL" } }
            is Name -> text(value, path, 61).also { require(namePattern.matches(it)) { "$path must match ${namePattern.pattern}" } }
            is TextList -> list(value, path, prop.maxItems).mapIndexed { i, item -> text(item, "$path[$i]", prop.max) }
            is TextMap -> {
                require(value.isObject && value.size() <= 20) { "$path must be an object with at most 20 entries" }
                value.properties().associate { (k, v) ->
                    require(namePattern.matches(k)) { "$path has an invalid name" }
                    k to text(v, "$path.$k", 5_000)
                }
            }
            is Items -> list(value, path, prop.maxItems).mapIndexed { i, item -> props(item, "$path[$i]", prop.fields) }
        }

        private fun list(value: JsonNode, path: String, max: Int): List<JsonNode> {
            require(value.isArray && value.size() <= max) { "$path must be a list with at most $max entries" }
            return value.values().toList()
        }

        private fun text(value: JsonNode, path: String, max: Int): String {
            require(value.isString) { "$path must be a text" }
            return value.asString().also { require(it.length <= max) { "$path is longer than $max characters" } }
        }
    }

    /** The catalog as data, for generated types and documentation. */
    fun describe(): Map<String, Any> = mapOf(
        "maxDepth" to MAX_DEPTH,
        "maxNodes" to MAX_NODES,
        "root" to root,
        "components" to components.map { (name, c) ->
            linkedMapOf<String, Any>("name" to name, "description" to c.description, "props" to describe(c.props))
                .also { out -> c.children?.let { out["children"] = it } }
        },
    )

    private fun describe(props: Map<String, Prop>): List<Map<String, Any>> = props.map { (name, p) ->
        val out = linkedMapOf<String, Any>("name" to name, "kind" to p.javaClass.simpleName.replaceFirstChar { it.lowercase() }, "description" to p.description)
        if (p.required) out["required"] = true
        when (p) {
            is Text -> out["max"] = p.max
            is Choice -> out["values"] = p.values
            is Number -> { out["min"] = p.min; out["max"] = p.max }
            is TextList -> { out["maxItems"] = p.maxItems; out["max"] = p.max }
            is Items -> { out["maxItems"] = p.maxItems; out["fields"] = describe(p.fields) }
            is Flag, is Url, is Name, is TextMap -> Unit
        }
        out
    }
}
