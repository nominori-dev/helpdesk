package com.nominori.helpdesk.mcp.protocol

import com.nominori.helpdesk.mcp.dto.AgentPrincipal
import com.nominori.helpdesk.mcp.dto.AgentScope
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.info.BuildProperties
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode

/**
 * The Model Context Protocol over Streamable HTTP, stateless (ADR-0011): each POST carries one JSON-RPC message (or a
 * batch, in protocol versions that have them) and gets one JSON response; no sessions and no server-initiated messages. Implements `initialize`, `ping`,
 * `tools/list` and `tools/call`.
 */
@Component
class McpServer(
    private val tools: McpTools,
    private val json: JsonMapper,
    build: ObjectProvider<BuildProperties>,
) {
    private val version = build.ifAvailable?.version ?: "dev"
    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * The JSON response to [message], or null for notifications and responses (HTTP 202, no body). [version] is the
     * `MCP-Protocol-Version` header; versions with batches (up to 2025-03-26) do not send it.
     */
    fun handle(principal: AgentPrincipal, message: JsonNode, version: String?): JsonNode? {
        if (!message.isArray || (version != null && version !in BATCH_VERSIONS)) return handle(principal, message)
        if (message.isEmpty) return error(null, INVALID_REQUEST, "Empty batch")
        if (message.size() > MAX_BATCH) return error(null, INVALID_REQUEST, "At most $MAX_BATCH messages in a batch")
        val responses = json.createArrayNode()
        for (m in message) handle(principal, m)?.let { responses.add(it) }
        return responses.takeIf { !it.isEmpty }
    }

    private fun handle(principal: AgentPrincipal, message: JsonNode): JsonNode? {
        if (!message.isObject || message.path("jsonrpc").asString("") != "2.0") return error(null, INVALID_REQUEST, "Not a JSON-RPC 2.0 message")
        val id = message.get("id")?.takeIf { !it.isNull }
        val method = message.path("method").takeIf { it.isString }?.asString()
        if (method == null) return if (id != null && (message.has("result") || message.has("error"))) null else error(id, INVALID_REQUEST, "method is required")
        if (id == null) return null // notification (notifications/initialized, cancelled ...): nothing to answer
        val params = message.path("params")
        return try {
            when (method) {
                "initialize" -> result(id, initialize(principal, params))
                "ping" -> result(id, json.createObjectNode())
                "tools/list" -> result(id, listTools(principal))
                "tools/call" -> result(id, callTool(principal, params))
                "resources/list" -> result(id, json.createObjectNode().set("resources", json.createArrayNode()))
                "prompts/list" -> result(id, json.createObjectNode().set("prompts", json.createArrayNode()))
                else -> error(id, METHOD_NOT_FOUND, "Method not found: $method")
            }
        } catch (e: InvalidParams) {
            error(id, INVALID_PARAMS, e.message!!)
        }
    }

    private class InvalidParams(message: String) : RuntimeException(message)

    private fun initialize(p: AgentPrincipal, params: JsonNode): ObjectNode {
        val requested = params.path("protocolVersion").asString("")
        val node = json.createObjectNode()
        node.put("protocolVersion", if (requested in SUPPORTED_VERSIONS) requested else SUPPORTED_VERSIONS.first())
        node.set("capabilities", json.createObjectNode().set("tools", json.createObjectNode().put("listChanged", false)))
        node.set("serverInfo", json.createObjectNode().put("name", "helpdesk").put("title", "Helpdesk").put("version", version))
        val projects = p.projectIds?.sorted()?.joinToString(", ", prefix = "projects ") ?: "all projects"
        node.put(
            "instructions",
            "Helpdesk: bug reports of applications and live logs of monitored applications. You act as user " +
                "'${p.username}' (${p.role}) with scopes ${p.scopes.joinToString(" ") { it.value }.ifEmpty { "none" }}, " +
                "limited to $projects. Use list_projects and list_apps to find ids." +
                (if (p.has(AgentScope.LAYOUTS_WRITE)) " You can also design the user's web UI with save_layout." else ""),
        )
        return node
    }

    private fun listTools(p: AgentPrincipal): ObjectNode {
        val list = json.createArrayNode()
        for (t in tools.all.filter { it.allowedFor(p) }) {
            val node = json.createObjectNode()
            node.put("name", t.name)
            node.put("title", t.title)
            node.put("description", t.description)
            node.set("inputSchema", json.valueToTree<JsonNode>(t.inputSchema))
            node.set(
                "annotations",
                json.createObjectNode().put("title", t.title).put("readOnlyHint", t.readOnly)
                    .put("destructiveHint", t.destructive).put("idempotentHint", t.readOnly).put("openWorldHint", false),
            )
            list.add(node)
        }
        return json.createObjectNode().set("tools", list)
    }

    private fun callTool(p: AgentPrincipal, params: JsonNode): ObjectNode {
        val name = params.path("name").takeIf { it.isString }?.asString() ?: throw InvalidParams("name is required")
        val tool = tools.find(name)?.takeIf { it.allowedFor(p) } ?: throw InvalidParams("Unknown tool: $name")
        val args = params.path("arguments").takeIf { it.isObject } ?: json.createObjectNode()
        return try {
            // One copy of the result, as text: clients pass `content` to the model, and many count
            // `structuredContent` against the same output budget. Plain text where the tool has a denser form.
            val out = when (val value = tool.call(p, args)) {
                is ToolText -> value.text
                else -> json.writeValueAsString(value)
            }
            if (out.length > MAX_RESULT_CHARS) {
                throw ToolException("The result is too large (${out.length / 1000}k characters). Narrow the query: lower limit, filters or a shorter time range.")
            }
            val node = json.createObjectNode()
            node.set("content", json.createArrayNode().add(text(out)))
            node.put("isError", false)
        } catch (e: Exception) {
            val message = when (e) {
                is ToolException, is NoSuchElementException, is IllegalArgumentException, is IllegalStateException -> e.message ?: "Failed"
                else -> {
                    log.warn("MCP tool {} failed for {}", name, p.username, e)
                    "Internal error"
                }
            }
            json.createObjectNode().set("content", json.createArrayNode().add(text(message))).put("isError", true)
        }
    }

    private fun text(value: String) = json.createObjectNode().put("type", "text").put("text", value)

    private fun result(id: JsonNode, result: JsonNode): JsonNode =
        json.createObjectNode().put("jsonrpc", "2.0").set("id", id).set("result", result)

    fun error(id: JsonNode?, code: Int, message: String): JsonNode {
        val node = json.createObjectNode().put("jsonrpc", "2.0")
        node.set("id", id ?: json.nullNode())
        node.set("error", json.createObjectNode().put("code", code).put("message", message))
        return node
    }

    companion object {
        /** Newest first; the client's version is used when we support it. */
        val SUPPORTED_VERSIONS = listOf("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")
        private val BATCH_VERSIONS = setOf("2025-03-26", "2024-11-05")
        private const val MAX_BATCH = 20
        const val PARSE_ERROR = -32700
        const val INVALID_REQUEST = -32600
        const val METHOD_NOT_FOUND = -32601
        const val INVALID_PARAMS = -32602
    }
}

/** Largest tool result sent to a client; Claude Code's default limit is about 25,000 tokens (~100,000 characters). */
private const val MAX_RESULT_CHARS = 80_000
