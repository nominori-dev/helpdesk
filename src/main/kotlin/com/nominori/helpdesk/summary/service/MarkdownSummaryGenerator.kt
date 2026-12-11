package com.nominori.helpdesk.summary.service

import com.nominori.helpdesk.summary.dto.SummaryInput
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/** Builds the anonymised markdown that goes into issues and webhooks. */
@Component
class MarkdownSummaryGenerator(
    private val anonymizer: Anonymizer,
    private val json: JsonMapper,
) : SummaryGenerator {
    override fun generate(r: SummaryInput): String = buildString {
        appendLine("# ${oneLine(text(r.title))}")
        appendLine()
        appendLine("- **Severity:** ${r.severity}")
        r.appVersion?.takeIf { it.isNotBlank() }?.let { appendLine("- **App version:** ${oneLine(text(it))}") }
        r.os?.takeIf { it.isNotBlank() }?.let { appendLine("- **OS:** ${oneLine(text(it))}") }
        appendLine("- **Reported:** ${r.receivedAt}")

        section("Description", r.description)
        section("Reproduction steps", r.reproSteps)
        r.stackTrace?.takeIf { it.isNotBlank() }?.let {
            appendLine()
            appendLine("## Stack trace")
            appendLine()
            appendLine("```")
            appendLine(anonymizer.apply(it).replace("```", "'''"))
            appendLine("```")
        }
        val meta = metadataLines(r.metadata)
        if (meta.isNotEmpty()) {
            appendLine()
            appendLine("## Technical details")
            appendLine()
            meta.forEach(::appendLine)
        }
    }.trimEnd() + "\n"

    private fun StringBuilder.section(heading: String, body: String?) {
        if (body.isNullOrBlank()) return
        appendLine()
        appendLine("## $heading")
        appendLine()
        appendLine(text(body).trim())
    }

    private fun metadataLines(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val node: JsonNode = runCatching { json.readTree(raw) }.getOrNull() ?: return emptyList()
        return node.properties().map { (k, v) ->
            val value = if (v.isString) v.asString() else v.toString()
            "- **${oneLine(text(k))}:** ${oneLine(text(value))}"
        }
    }

    /** Anonymised free text with `<` escaped, so user-supplied HTML shows as text instead of altering the layout. */
    private fun text(raw: String?) = anonymizer.apply(raw).replace("<", "&lt;")

    private fun oneLine(s: String) = s.replace(Regex("\\s+"), " ").trim()
}
