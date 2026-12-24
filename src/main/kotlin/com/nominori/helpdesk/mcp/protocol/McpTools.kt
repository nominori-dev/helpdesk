package com.nominori.helpdesk.mcp.protocol

import com.nominori.helpdesk.mcp.dto.AgentPrincipal
import com.nominori.helpdesk.mcp.dto.AgentScope
import com.nominori.helpdesk.mcp.dto.cutMiddle
import com.nominori.helpdesk.mcp.dto.toAgentReport
import com.nominori.helpdesk.layout.dto.LayoutCatalog
import com.nominori.helpdesk.layout.dto.LayoutDto
import com.nominori.helpdesk.layout.dto.LayoutSpec
import com.nominori.helpdesk.layout.dto.MAX_LAYOUT_DESCRIPTION
import com.nominori.helpdesk.layout.dto.MAX_LAYOUT_NAME
import com.nominori.helpdesk.layout.service.LayoutService
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.report.dto.CreateIssueRequest
import com.nominori.helpdesk.report.dto.ReportFilter
import com.nominori.helpdesk.report.dto.ReportStatus
import com.nominori.helpdesk.report.dto.Severity
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.service.ReportPipelineGateway
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.telemetry.dto.LogQuery
import com.nominori.helpdesk.telemetry.dto.MonitoredLogLine
import com.nominori.helpdesk.telemetry.service.TelemetryService
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeParseException

/** A tool error shown to the model (`isError: true`), not a protocol error. */
class ToolException(message: String) : RuntimeException(message)

/**
 * One MCP tool. [scopes]: the agent needs at least one of them. [readOnly] and [destructive] become the tool's
 * annotations, which clients use to decide when to ask the user.
 */
/** A tool result sent as plain text instead of JSON, where that is denser and easier for a model to read. */
class ToolText(val text: String)

class McpTool(
    val name: String,
    val title: String,
    val description: String,
    val scopes: Set<AgentScope>,
    val readOnly: Boolean,
    val inputSchema: Map<String, Any>,
    val destructive: Boolean = false,
    val call: (AgentPrincipal, JsonNode) -> Any,
) {
    fun allowedFor(p: AgentPrincipal) = scopes.any(p::has)
}

/**
 * The tools of the helpdesk MCP server (ADR-0011). Each acts with the permissions of the token's user and only
 * within the token's projects: a report or source of another project is "not found".
 */
@Component
class McpTools(
    private val reports: ReportService,
    private val pipeline: ReportPipelineGateway,
    private val projects: ProjectService,
    private val telemetry: TelemetryService,
    private val layouts: LayoutService,
) {
    val all: List<McpTool> = listOf(
        McpTool(
            "list_projects", "List projects",
            "Projects this agent can see. Bug reports and telemetry sources belong to a project.",
            setOf(AgentScope.REPORTS_READ, AgentScope.TELEMETRY_READ), readOnly = true,
            inputSchema = schema(),
        ) { p, _ -> mapOf("projects" to projects.list().filter { p.canSeeProject(it.id) }) },

        McpTool(
            "search_reports", "Search bug reports",
            "Search bug reports, newest first. All filters are optional. `query` matches title and description, " +
                "or a report id like `#42`. `status` is the automatic pipeline state; `workflowStatus` is the board column.",
            setOf(AgentScope.REPORTS_READ), readOnly = true,
            inputSchema = schema(
                "projectId" to integer("Only this project"),
                "query" to string("Text in title or description, or a report id"),
                "workflowStatus" to enum(WorkflowStatus.entries.map { it.name }, "Board column"),
                "status" to enum(ReportStatus.entries.map { it.name }, "Pipeline state"),
                "severity" to enum(Severity.entries.map { it.name }, "Severity"),
                "limit" to integer("Results per page, 1-100 (default 20)"),
                "page" to integer("Page number, from 0"),
            ),
        ) { p, a -> searchReports(p, a) },

        McpTool(
            "get_report", "Get a bug report",
            "Everything about one bug report: description, stack trace, reproduction steps, metadata " +
                "and the pipeline steps that ran for it (e.g. created GitHub/GitLab issues). Very long fields are " +
                "cut in the middle.",
            setOf(AgentScope.REPORTS_READ), readOnly = true,
            inputSchema = schema("id" to integer("Report id"), required = listOf("id")),
        ) { p, a ->
            val id = a.requiredLong("id")
            val detail = reports.detail(id)?.takeIf { p.canSeeProject(it.project.id) } ?: throw ToolException("Report $id not found")
            mapOf(
                "report" to detail.toAgentReport(),
                "pipelineSteps" to pipeline.executions(id).takeLast(MAX_STEPS).map { it.copy(message = it.message?.cutMiddle(500)) },
            )
        },

        McpTool(
            "create_report", "Create a bug report",
            "Creates a bug report in a project, like a person entering an issue in the web UI.",
            setOf(AgentScope.REPORTS_WRITE), readOnly = false,
            inputSchema = schema(
                "projectId" to integer("Project id (see list_projects)"),
                "title" to string("Short summary, at most 300 characters"),
                "description" to string("What happened"),
                "severity" to enum(Severity.entries.map { it.name }, "Default MEDIUM"),
                "reproSteps" to string("Steps to reproduce"),
                "appVersion" to string("Application version"),
                "os" to string("Operating system or environment"),
                "runPipeline" to mapOf("type" to "boolean", "description" to "Run the project's pipeline (may create issues in GitHub/GitLab). Default false."),
                required = listOf("projectId", "title"),
            ),
        ) { p, a ->
            val projectId = a.requiredLong("projectId")
            if (!p.canSeeProject(projectId) || projects.get(projectId) == null) throw ToolException("Project $projectId not found")
            val title = a.requiredText("title").take(300)
            reports.createManual(
                CreateIssueRequest(
                    projectId, title, a.text("description")?.take(20_000), a.enumValue<Severity>("severity") ?: Severity.MEDIUM,
                    a.text("appVersion")?.take(100), a.text("os")?.take(150), a.text("reproSteps")?.take(20_000),
                    a.path("runPipeline").asBoolean(false),
                ),
                agent = p.label,
            )
        },

        McpTool(
            "set_report_status", "Move a bug report",
            "Moves a bug report to another board column (workflow status). Resolving or closing it also closes " +
                "linked GitHub/GitLab issues when status sync is on.",
            setOf(AgentScope.REPORTS_WRITE), readOnly = false,
            inputSchema = schema(
                "id" to integer("Report id"),
                "workflowStatus" to enum(WorkflowStatus.entries.map { it.name }, "New column"),
                required = listOf("id", "workflowStatus"),
            ),
        ) { p, a ->
            val id = a.requiredLong("id")
            reports.detail(id)?.takeIf { p.canSeeProject(it.project.id) } ?: throw ToolException("Report $id not found")
            val status = a.enumValue<WorkflowStatus>("workflowStatus") ?: throw ToolException("workflowStatus is required")
            reports.moveToWorkflow(id, status)
            mapOf("id" to id, "workflowStatus" to status)
        },

        McpTool(
            "list_apps", "List monitored applications",
            "Telemetry sources (applications) with their background monitoring state and last health check. Only " +
                "monitored sources have logs available to get_app_logs.",
            setOf(AgentScope.TELEMETRY_READ), readOnly = true,
            inputSchema = schema("projectId" to integer("Only this project")),
        ) { p, a ->
            val only = a.long("projectId")
            val apps = telemetry.list(p.projectIds).filter { only == null || it.projectId == only }.map { s ->
                val m = telemetry.monitorStatus(s.id)
                mapOf(
                    "id" to s.id, "name" to s.name, "projectId" to s.projectId, "kind" to s.kind, "monitored" to s.monitored,
                    "health" to m.health, "healthCheckedAt" to m.healthAt?.let(Instant::ofEpochMilli), "errors" to m.errors,
                    "bufferedLogLines" to m.bufferedLines, "oldestLogAt" to m.oldestLineAt?.let(Instant::ofEpochMilli),
                )
            }
            mapOf("apps" to apps)
        },

        McpTool(
            "get_app_logs", "Read application logs",
            "Recent log lines of a monitored application as text, one per line (`<time> <LEVEL> <text>`), oldest " +
                "first: the newest `limit` that match, cut to about 40,000 characters. Logs are kept in memory for a " +
                "limited time (by default 24 hours, at most 5000 lines per application). Start with minLevel WARN or a " +
                "short `since`, then narrow with `contains`.",
            setOf(AgentScope.TELEMETRY_READ), readOnly = true,
            inputSchema = schema(
                "appId" to integer("Application (telemetry source) id, see list_apps"),
                "minLevel" to enum(listOf("TRACE", "DEBUG", "INFO", "WARN", "ERROR", "FATAL"), "Lowest level to include"),
                "contains" to string("Case-insensitive text the line must contain"),
                "since" to string("Only lines after this: ISO-8601 time (2026-12-13T10:00:00Z) or a duration like 15m, 2h, 1d"),
                "limit" to integer("Lines to return, 1-500 (default 100)"),
                required = listOf("appId"),
            ),
        ) { p, a ->
            val id = a.requiredLong("appId")
            telemetry.list(p.projectIds).firstOrNull { it.id == id } ?: throw ToolException("Application $id not found")
            val query = LogQuery(a.text("minLevel"), a.text("contains"), a.text("since")?.let(::since), (a.long("limit") ?: 100).toInt().coerceIn(1, 500))
            val result = try {
                telemetry.recentLogs(id, query)
            } catch (e: IllegalStateException) {
                throw ToolException(e.message!!)
            }
            ToolText(formatLogs(id, result.lines, result.matched, result.buffered))
        },

        McpTool(
            "list_layouts", "List UI layouts",
            "Layouts of the user's Helpdesk web UI: built-in ones and their own, and which one is in use (`active`).",
            setOf(AgentScope.LAYOUTS_WRITE), readOnly = true,
            inputSchema = schema(),
        ) { p, _ -> layouts.list(p.username).let { l -> mapOf("active" to l.active, "layouts" to l.layouts.map(::layoutSummary)) } },

        McpTool(
            "get_layout", "Get a UI layout",
            "Everything a layout sets. Read the layout in use before changing it, so that you change only what was asked.",
            setOf(AgentScope.LAYOUTS_WRITE), readOnly = true,
            inputSchema = schema("id" to string("Layout id, see list_layouts"), required = listOf("id")),
        ) { p, a -> layouts.get(p.username, a.requiredText("id")).let { layoutSummary(it) + ("spec" to it.spec) } },

        McpTool(
            "save_layout", "Design a UI layout",
            "Creates a layout of the user's Helpdesk web UI, or changes one of their own. A layout arranges standard " +
                "components, which stay responsive on every screen; it cannot contain CSS, HTML or scripts, and it can hide " +
                "but not remove. `spec` holds only what should differ from `baseId` (new layout) or from the layout `id` " +
                "(change). Built-in layouts cannot be changed: save a new one based on them. Colours and the light or dark " +
                "theme are not part of a layout.",
            setOf(AgentScope.LAYOUTS_WRITE), readOnly = false,
            inputSchema = schema(
                "id" to string("Layout to change; leave out to create one"),
                "name" to string("Name shown to the user, at most $MAX_LAYOUT_NAME characters. Required for a new layout."),
                "description" to string("What it is for, at most $MAX_LAYOUT_DESCRIPTION characters"),
                "baseId" to string("New layouts: the layout to start from (default DEFAULT)"),
                "spec" to LayoutCatalog.jsonSchema(),
                "apply" to mapOf("type" to "boolean", "description" to "Also switch the user's web UI to it. Default false: they can select it themselves."),
                required = listOf("spec"),
            ),
        ) { p, a -> saveLayout(p, a) },

        McpTool(
            "apply_layout", "Switch the UI layout",
            "Switches the user's web UI to a layout. Open pages follow within about 15 seconds. Use DEFAULT to go back to the default layout.",
            setOf(AgentScope.LAYOUTS_WRITE), readOnly = false,
            inputSchema = schema("id" to string("Layout id, see list_layouts"), required = listOf("id")),
        ) { p, a -> mapOf("active" to layouts.select(p.username, a.requiredText("id")).active) },
    )

    private fun layoutSummary(l: LayoutDto): Map<String, Any?> =
        mapOf("id" to l.id, "name" to l.name, "description" to l.description, "builtIn" to l.builtIn)

    private fun saveLayout(p: AgentPrincipal, a: JsonNode): Any {
        val id = a.text("id")
        val current = id?.let { layouts.get(p.username, it) }
        val base: LayoutSpec = (current ?: layouts.get(p.username, a.text("baseId") ?: "DEFAULT")).spec
        val patch = a.path("spec").takeIf { it.isObject } ?: throw ToolException("spec must be an object")
        val spec = LayoutCatalog.merge(base, patch)
        val saved = if (current == null) {
            layouts.create(p.username, a.requiredText("name"), a.text("description"), spec, p.label)
        } else {
            layouts.update(p.username, current.id, a.text("name") ?: current.name, a.text("description") ?: current.description, spec, p.label)
        }
        val active = if (a.path("apply").asBoolean(false)) layouts.select(p.username, saved.id).active else layouts.list(p.username).active
        return layoutSummary(saved) + mapOf("active" to (active == saved.id), "spec" to saved.spec)
    }

    fun find(name: String) = all.firstOrNull { it.name == name }

    /**
     * Log lines as plain text, one per line (`<time> <LEVEL> <text>`), newest last. Long lines are cut and the
     * oldest lines dropped to stay within [LOG_BUDGET_CHARS], so one call never floods the agent's context.
     */
    private fun formatLogs(appId: Long, lines: List<MonitoredLogLine>, matched: Int, buffered: Int): String {
        val rendered = ArrayDeque<String>()
        var used = 0
        for (l in lines.asReversed()) {
            val text = l.text.trimEnd().let { if (it.length > MAX_LINE_CHARS) it.take(MAX_LINE_CHARS) + " …[cut]" else it }
            val extra = listOfNotNull(
                l.service?.let { "service=$it" },
                l.attributes?.takeIf { it.isNotEmpty() }?.entries?.joinToString(" ") { "${it.key}=${it.value}" },
            ).joinToString(" ").take(MAX_LINE_CHARS)
            val entry = "${Instant.ofEpochMilli(l.at ?: l.receivedAt)} ${l.level ?: "-"} $text" + (if (extra.isEmpty()) "" else "\n    $extra")
            if (used + entry.length > LOG_BUDGET_CHARS && rendered.isNotEmpty()) break
            rendered.addFirst(entry)
            used += entry.length + 1
        }
        val header = buildString {
            append("App $appId: $matched of $buffered buffered lines match")
            if (rendered.size < matched) append("; showing the newest ${rendered.size}")
            if (rendered.size < lines.size) append(" (size limit reached: narrow with since, contains or minLevel)")
            append('.')
        }
        return if (rendered.isEmpty()) header else header + "\n" + rendered.joinToString("\n")
    }

    private fun searchReports(p: AgentPrincipal, a: JsonNode): Any {
        val projectId = a.long("projectId")
        if (projectId != null && !p.canSeeProject(projectId)) return mapOf("reports" to emptyList<Any>(), "total" to 0)
        val filter = ReportFilter(
            projectId = projectId, projectIds = p.projectIds, status = a.enumValue<ReportStatus>("status"),
            workflowStatus = a.enumValue<WorkflowStatus>("workflowStatus"), severity = a.enumValue<Severity>("severity"),
            q = a.text("query"),
        )
        val size = (a.long("limit") ?: 20).toInt().coerceIn(1, 100)
        val page = (a.long("page") ?: 0).toInt().coerceAtLeast(0)
        val result = reports.search(filter, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "receivedAt")))
        return mapOf("reports" to result.content, "total" to result.totalElements, "page" to page, "pages" to result.totalPages)
    }

    private fun since(value: String): Long {
        val v = value.trim()
        Regex("^(\\d+)\\s*([smhd])$").matchEntire(v.lowercase())?.let { m ->
            val n = m.groupValues[1].toLong()
            val d = when (m.groupValues[2]) { "s" -> Duration.ofSeconds(n); "m" -> Duration.ofMinutes(n); "h" -> Duration.ofHours(n); else -> Duration.ofDays(n) }
            return System.currentTimeMillis() - d.toMillis()
        }
        return try {
            Instant.parse(v).toEpochMilli()
        } catch (e: DateTimeParseException) {
            throw ToolException("since must be an ISO-8601 time or a duration like 15m")
        }
    }

    private companion object {
        fun schema(vararg props: Pair<String, Any>, required: List<String> = emptyList()): Map<String, Any> = buildMap {
            put("type", "object")
            put("properties", mapOf(*props))
            if (required.isNotEmpty()) put("required", required)
            put("additionalProperties", false)
        }

        fun string(description: String) = mapOf("type" to "string", "description" to description)
        fun integer(description: String) = mapOf("type" to "integer", "description" to description)
        fun enum(values: List<String>, description: String) = mapOf("type" to "string", "enum" to values, "description" to description)

        fun JsonNode.text(name: String): String? = path(name).takeIf { it.isString }?.asString()?.trim()?.ifEmpty { null }
        fun JsonNode.requiredText(name: String) = text(name) ?: throw ToolException("$name is required")
        fun JsonNode.long(name: String): Long? = path(name).let { n ->
            when {
                n.isIntegralNumber -> n.asLong()
                n.isString -> n.asString().trim().removePrefix("#").toLongOrNull()
                else -> null
            }
        }
        fun JsonNode.requiredLong(name: String) = long(name) ?: throw ToolException("$name must be a number")
        inline fun <reified E : Enum<E>> JsonNode.enumValue(name: String): E? = text(name)?.let { v ->
            enumValues<E>().firstOrNull { it.name.equals(v, ignoreCase = true) } ?: throw ToolException(
                "$name must be one of ${enumValues<E>().joinToString { it.name }}",
            )
        }
    }
}

private const val MAX_STEPS = 20
private const val MAX_LINE_CHARS = 2_000
private const val LOG_BUDGET_CHARS = 40_000
