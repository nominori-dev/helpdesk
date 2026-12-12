package com.nominori.helpdesk.pipeline.action

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.ExternalIssueRef
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.provider.HttpSupport
import com.nominori.helpdesk.connection.provider.value
import com.nominori.helpdesk.pipeline.model.StepType
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.stereotype.Component

@Component
class GithubActionHandler(private val http: HttpSupport) : ActionHandler {
    override val type = StepType.GITHUB
    override val fields = listOf(
        FieldSpec("repo", "Repository", placeholder = "owner/name"),
        FieldSpec("labels", "Labels (comma separated)", required = false, placeholder = "bug,auto-reported"),
    )

    override fun execute(ctx: ActionContext, connection: Map<String, String>, config: Map<String, String>): ActionResult =
        classifiedHttpCall {
            val repo = config.value("repo")
            require(Regex("[\\w.-]+/[\\w.-]+").matches(repo)) { "Repository must look like owner/name" }
            val base = http.requireHttpUrl(connection.value("apiUrl", "https://api.github.com")).toString().trimEnd('/')
            val body = mapOf("title" to ctx.title, "body" to ctx.summary, "labels" to http.labels(config["labels"]))
            val response = http.client.post().uri("$base/repos/$repo/issues")
                .header("Authorization", "Bearer ${connection.value("token")}")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .contentType(MediaType.APPLICATION_JSON)
                .body(http.json.writeValueAsString(body))
                .retrieve().body(String::class.java).orEmpty()
            val node = http.json.readTree(response)
            val url = node.path("html_url").asString("")
            val number = node.path("number").asLong(0)
            ActionResult(
                true, "GitHub issue created", url.ifBlank { null },
                externalRef = if (number > 0) ExternalIssueRef(repo, number) else null,
            )
        }
}

@Component
class GitlabActionHandler(private val http: HttpSupport) : ActionHandler {
    override val type = StepType.GITLAB
    override val fields = listOf(
        FieldSpec("projectId", "Project ID or path", placeholder = "12345 or group/project"),
        FieldSpec("labels", "Labels (comma separated)", required = false, placeholder = "bug,auto-reported"),
    )

    override fun execute(ctx: ActionContext, connection: Map<String, String>, config: Map<String, String>): ActionResult =
        classifiedHttpCall {
            val base = http.requireHttpUrl(connection.value("baseUrl", "https://gitlab.com")).toString().trimEnd('/')
            val body = mapOf(
                "title" to ctx.title,
                "description" to ctx.summary,
                "labels" to http.labels(config["labels"]).joinToString(","),
            )
            // The template variable is URL-encoded strictly, so "group/project" becomes group%2Fproject.
            val response = http.client.post().uri("$base/api/v4/projects/{id}/issues", config.value("projectId"))
                .header("PRIVATE-TOKEN", connection.value("token"))
                .contentType(MediaType.APPLICATION_JSON)
                .body(http.json.writeValueAsString(body))
                .retrieve().body(String::class.java).orEmpty()
            val node = http.json.readTree(response)
            val url = node.path("web_url").asString("")
            val iid = node.path("iid").asLong(0)
            val project = node.path("project_id").asLong(0).takeIf { it > 0 }?.toString() ?: config.value("projectId")
            ActionResult(
                true, "GitLab issue created", url.ifBlank { null },
                externalRef = if (iid > 0) ExternalIssueRef(project, iid) else null,
            )
        }
}

@Component
class CustomHttpActionHandler(private val http: HttpSupport) : ActionHandler {
    override val type = StepType.CUSTOM_HTTP
    override val fields = listOf(
        FieldSpec("method", "Method", default = "POST", placeholder = "POST, PUT or PATCH"),
        FieldSpec(
            "body", "JSON payload template", multiline = true,
            default = "{\n  \"title\": \"{{report.title}}\",\n  \"severity\": \"{{report.severity}}\",\n  \"markdown\": \"{{summary}}\"\n}",
            placeholder = "Variables: {{report.title}} {{summary}} {{steps.github.url}} …"
        ),
    )

    override fun execute(ctx: ActionContext, connection: Map<String, String>, config: Map<String, String>): ActionResult =
        classifiedHttpCall {
            val uri = http.requireHttpUrl(connection.value("url"))
            val method = HttpMethod.valueOf(config.value("method", "POST").uppercase())
            require(method in setOf(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH)) { "Method must be POST, PUT or PATCH" }
            val payload = Templates.render(config.value("body"), ctx.vars, jsonEscape = true, json = http.json)
            http.json.readTree(payload) // fail early on a payload that is not valid JSON after substitution

            val headers = http.parseHeaders(connection["headers"])
            val spec = http.client.method(method).uri(uri)
            if (headers.none { it.first.equals("Content-Type", true) }) spec.contentType(MediaType.APPLICATION_JSON)
            headers.forEach { (k, v) -> spec.header(k, v) }
            val status = spec.body(payload).retrieve().toBodilessEntity().statusCode
            ActionResult(true, "HTTP ${status.value()}")
        }
}
