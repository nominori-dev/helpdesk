package com.nominori.helpdesk.layout.dto

import tools.jackson.core.type.TypeReference
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.jacksonMapperBuilder

/**
 * Every field of a [LayoutSpec] with its allowed values: the one place that validates layouts, completes partial
 * ones and describes them to agents ([jsonSchema]).
 */
object LayoutCatalog {
    private sealed class Field(val values: List<String>, val description: String)
    private class Choice(values: List<String>, description: String) : Field(values, description)

    /** All values in some order; values left out keep their previous order after the given ones. */
    private class Order(values: List<String>, description: String) : Field(values, description)

    /** Some of the values. With [keepOne] not all of them; [fixed] values can never be in it. */
    private class Selection(
        values: List<String>, description: String, val keepOne: Boolean = true, val fixed: Set<String> = emptySet(),
    ) : Field(values, description)

    private inline fun <reified E : Enum<E>> names() = enumValues<E>().map { it.name }

    private const val ORDER = "Items listed first come first; items left out keep their order after them."

    private val sections: Map<String, Map<String, Field>> = mapOf(
        "shell" to mapOf(
            "nav" to Choice(names<NavPosition>(), "Navigation: tabs on top, a sidebar with labels, or a narrow rail of icons. Phones always get tabs on top."),
            "navLabels" to Choice(names<NavLabels>(), "Whether navigation items on top or in the sidebar show an icon next to the text"),
            "width" to Choice(names<ContentWidth>(), "Width of the page content on large screens"),
            "density" to Choice(names<Density>(), "Spacing of everything"),
            "corners" to Choice(names<Corners>(), "Corner radius of cards and controls"),
            "startPage" to Choice(names<PageId>(), "Page opened first. REPORTS is used when the user's role cannot open it."),
        ),
        "pages" to mapOf(
            "order" to Order(names<PageId>(), "Navigation order. $ORDER"),
            "hidden" to Selection(names<PageId>(), "Pages moved from the navigation into its 'More' menu"),
        ),
        "reports" to mapOf(
            "view" to Choice(names<ReportsView>(), "Reports list as a table or as cards. Phones always get cards."),
            "filters" to Choice(names<FiltersPosition>(), "Filters above the list, or in a column beside it on large screens"),
            "order" to Order(names<ReportColumn>(), "Order of the table's columns. $ORDER"),
            "hidden" to Selection(names<ReportColumn>(), "Hidden columns. TITLE cannot be hidden.", fixed = setOf("TITLE")),
        ),
        "board" to mapOf(
            "view" to Choice(names<BoardView>(), "Statuses side by side as columns, or stacked as rows with cards flowing in a grid"),
            "order" to Order(names<BoardStatus>(), "Order of the statuses. $ORDER"),
            "hidden" to Selection(names<BoardStatus>(), "Statuses collapsed to a small counter that opens them"),
            "hiddenFields" to Selection(names<CardField>(), "Details left out of the board's cards; the title always shows", keepOne = false),
        ),
        "report" to mapOf(
            "sidebarPosition" to Choice(names<SidebarPosition>(), "Side column of a report's page. BELOW puts it under the main column."),
            "order" to Order(names<ReportBlock>(), "Order of the blocks within their column. $ORDER"),
            "sidebar" to Selection(names<ReportBlock>(), "Blocks in the side column; all others are in the main column", keepOne = false),
            "hidden" to Selection(names<ReportBlock>(), "Blocks collapsed behind a 'Show hidden' button"),
        ),
        "projects" to mapOf("view" to Choice(names<CollectionView>(), "Projects as a grid of cards or a list")),
        "telemetry" to mapOf(
            "view" to Choice(names<CollectionView>(), "Applications as a grid of cards or a list"),
            "charts" to Choice(names<ChartSize>(), "Chart size on an application's dashboard: up to 4, 3 or 2 per row"),
        ),
        "settings" to mapOf(
            "order" to Order(names<SettingsSection>(), "Order of the sections. $ORDER"),
            "hidden" to Selection(names<SettingsSection>(), "Sections collapsed behind a 'Show hidden' button"),
        ),
    )

    private val json: JsonMapper = jacksonMapperBuilder().build()
    private val mapType = object : TypeReference<Map<String, Map<String, Any>>>() {}

    fun toJson(spec: LayoutSpec): JsonNode = json.valueToTree(spec)

    /**
     * [base] with the fields of [patch] changed. Throws [IllegalArgumentException] naming the field and its allowed
     * values when something in [patch] is unknown.
     */
    fun merge(base: LayoutSpec, patch: JsonNode): LayoutSpec = merge(base, patch, strict = true)

    /** A stored layout, which may be from another version: unknown fields and values are ignored, missing ones default. */
    fun read(stored: JsonNode): LayoutSpec = merge(LayoutSpec(), stored, strict = false)

    private fun merge(base: LayoutSpec, patch: JsonNode, strict: Boolean): LayoutSpec {
        val result = json.convertValue(base, mapType).mapValues { it.value.toMutableMap() }
        if (strict) requireObject(patch, "layout", sections.keys)
        for ((section, fields) in sections) {
            val given = patch.path(section)
            if (given.isMissingNode) continue
            if (strict) requireObject(given, section, fields.keys)
            for ((name, field) in fields) {
                val value = given.path(name).takeUnless { it.isMissingNode } ?: continue
                val target = result.getValue(section)
                resolve(field, "$section.$name", value, target.getValue(name), strict)?.let { target[name] = it }
            }
        }
        return json.convertValue(result, LayoutSpec::class.java)
    }

    /** The new value of a field, or null to keep [current]. */
    private fun resolve(field: Field, path: String, value: JsonNode, current: Any, strict: Boolean): Any? {
        if (field is Choice) {
            return value.takeIf { it.isString }?.asString()?.takeIf { it in field.values }
                ?: if (strict) throw IllegalArgumentException("$path must be one of ${field.values.joinToString()}") else null
        }
        if (!value.isArray) {
            require(!strict) { "$path must be a list of ${field.values.joinToString()}" }
            return null
        }
        val items = value.values().map { if (it.isString) it.asString() else "" }.distinct()
        val unknown = items.filter { it !in field.values }
        require(!strict || unknown.isEmpty()) { "$path can only contain ${field.values.joinToString()}" }
        val known = items - unknown.toSet()
        if (field is Order) return known + (current as List<*>).filter { it !in known }
        field as Selection
        require(!strict || known.none { it in field.fixed }) { "$path cannot contain ${field.fixed.joinToString()}" }
        val selected = known - field.fixed
        if (field.keepOne && selected.size == field.values.size) {
            require(!strict) { "$path cannot contain every item: at least one stays visible" }
            return null
        }
        return selected
    }

    private fun requireObject(node: JsonNode, path: String, allowed: Set<String>) {
        require(node.isObject) { "$path must be an object" }
        val unknown = node.propertyNames().filter { it !in allowed }
        require(unknown.isEmpty()) { "$path has unknown fields: ${unknown.take(5).joinToString { it.take(40) }}. Allowed: ${allowed.joinToString()}" }
    }

    /** JSON Schema of a partial layout, for tool descriptions. */
    fun jsonSchema(): Map<String, Any> = objectSchema(sections.mapValues { (_, fields) -> objectSchema(fields.mapValues { schema(it.value) }) })

    private fun schema(field: Field): Map<String, Any> = when (field) {
        is Choice -> mapOf("type" to "string", "enum" to field.values, "description" to field.description)
        else -> mapOf(
            "type" to "array", "items" to mapOf("type" to "string", "enum" to field.values), "description" to field.description,
        )
    }

    private fun objectSchema(properties: Map<String, Any>) =
        mapOf("type" to "object", "properties" to properties, "additionalProperties" to false)
}
