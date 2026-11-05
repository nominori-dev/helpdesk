package com.nominori.helpdesk.pipeline

import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import org.springframework.web.client.ResourceAccessException
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.time.Duration

/** Shared HTTP client with timeouts, and one retry on transient failures (5xx / IO errors). */
@Component
class HttpSupport(val json: JsonMapper) {
    val client: RestClient = RestClient.builder()
        .requestFactory(
            JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build())
                .apply { setReadTimeout(Duration.ofSeconds(20)) }
        ).build()

    fun run(block: () -> ActionResult): ActionResult {
        var last: ActionResult? = null
        repeat(2) { attempt ->
            try {
                return block()
            } catch (e: RestClientResponseException) {
                last = ActionResult(false, "HTTP ${e.statusCode.value()}: ${e.responseBodyAsString.take(300)}")
                if (!e.statusCode.is5xxServerError) return last
            } catch (e: ResourceAccessException) {
                last = ActionResult(false, "Connection error: ${e.message?.take(300)}")
            } catch (e: Exception) {
                return ActionResult(false, "${e.javaClass.simpleName}: ${e.message?.take(300)}")
            }
            if (attempt == 0) Thread.sleep(1000)
        }
        return last!!
    }

    fun requireHttpUrl(url: String): URI {
        val uri = URI.create(url.trim())
        require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) { "URL must be http(s): $url" }
        return uri
    }

    fun labels(raw: String?): List<String> = raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

private fun Map<String, String>.value(key: String, default: String = "") = this[key]?.takeIf { it.isNotBlank() } ?: default

@Component
class GithubActionHandler(private val http: HttpSupport) : ActionHandler {
    override val type = StepType.GITHUB
    override val fields = listOf(
        FieldSpec("repo", "Repository", placeholder = "owner/name"),
        FieldSpec("token", "Access token", secret = true, placeholder = "Fine-grained PAT with Issues: write"),
        FieldSpec("labels", "Labels (comma separated)", required = false, placeholder = "bug,auto-reported"),
        FieldSpec("apiUrl", "API URL", required = false, default = "https://api.github.com", placeholder = "GitHub Enterprise: https://ghe.example.com/api/v3"),
    )

    override fun execute(ctx: ActionContext, config: Map<String, String>): ActionResult = http.run {
        val repo = config.value("repo")
        require(Regex("[\\w.-]+/[\\w.-]+").matches(repo)) { "Repository must look like owner/name" }
        val base = http.requireHttpUrl(config.value("apiUrl", "https://api.github.com")).toString().trimEnd('/')
        val body = mapOf("title" to ctx.title, "body" to ctx.summary, "labels" to http.labels(config["labels"]))
        val response = http.client.post().uri("$base/repos/$repo/issues")
            .header("Authorization", "Bearer ${config.value("token")}")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .contentType(MediaType.APPLICATION_JSON)
            .body(http.json.writeValueAsString(body))
            .retrieve().body(String::class.java).orEmpty()
        val url = http.json.readTree(response).path("html_url").asString("")
        ActionResult(true, "GitHub issue created", url.ifBlank { null })
    }
}

@Component
class GitlabActionHandler(private val http: HttpSupport) : ActionHandler {
    override val type = StepType.GITLAB
    override val fields = listOf(
        FieldSpec("baseUrl", "GitLab URL", default = "https://gitlab.com"),
        FieldSpec("projectId", "Project ID or path", placeholder = "12345 or group/project"),
        FieldSpec("token", "Access token", secret = true, placeholder = "Project access token with api scope"),
        FieldSpec("labels", "Labels (comma separated)", required = false, placeholder = "bug,auto-reported"),
    )

    override fun execute(ctx: ActionContext, config: Map<String, String>): ActionResult = http.run {
        val base = http.requireHttpUrl(config.value("baseUrl", "https://gitlab.com")).toString().trimEnd('/')
        val body = mapOf(
            "title" to ctx.title,
            "description" to ctx.summary,
            "labels" to http.labels(config["labels"]).joinToString(","),
        )
        // The template variable is URL-encoded strictly, so "group/project" becomes group%2Fproject.
        val response = http.client.post().uri("$base/api/v4/projects/{id}/issues", config.value("projectId"))
            .header("PRIVATE-TOKEN", config.value("token"))
            .contentType(MediaType.APPLICATION_JSON)
            .body(http.json.writeValueAsString(body))
            .retrieve().body(String::class.java).orEmpty()
        val url = http.json.readTree(response).path("web_url").asString("")
        ActionResult(true, "GitLab issue created", url.ifBlank { null })
    }
}

@Component
class CustomHttpActionHandler(private val http: HttpSupport) : ActionHandler {
    override val type = StepType.CUSTOM_HTTP
    override val fields = listOf(
        FieldSpec("url", "URL", placeholder = "https://example.com/hooks/bugs"),
        FieldSpec("method", "Method", default = "POST", placeholder = "POST, PUT or PATCH"),
        FieldSpec(
            "headers", "Headers (one per line, Name: value)", secret = true, required = false, multiline = true,
            placeholder = "Authorization: Bearer abc123"
        ),
        FieldSpec(
            "body", "JSON payload template", multiline = true,
            default = "{\n  \"title\": \"{{report.title}}\",\n  \"severity\": \"{{report.severity}}\",\n  \"markdown\": \"{{summary}}\"\n}",
            placeholder = "Variables: {{report.title}} {{summary}} {{steps.github.url}} …"
        ),
    )

    override fun execute(ctx: ActionContext, config: Map<String, String>): ActionResult = http.run {
        val uri = http.requireHttpUrl(config.value("url"))
        val method = HttpMethod.valueOf(config.value("method", "POST").uppercase())
        require(method in setOf(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH)) { "Method must be POST, PUT or PATCH" }
        val payload = Templates.render(config.value("body"), ctx.vars, jsonEscape = true, json = http.json)
        http.json.readTree(payload) // fail early on a payload that is not valid JSON after substitution

        val headers = parseHeaders(config["headers"])
        val spec = http.client.method(method).uri(uri)
        if (headers.none { it.first.equals("Content-Type", true) }) spec.contentType(MediaType.APPLICATION_JSON)
        headers.forEach { (k, v) -> spec.header(k, v) }
        val status = spec.body(payload).retrieve().toBodilessEntity().statusCode
        ActionResult(true, "HTTP ${status.value()}")
    }

    private fun parseHeaders(raw: String?): List<Pair<String, String>> =
        raw.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val idx = line.indexOf(':')
            require(idx > 0) { "Invalid header line (expected 'Name: value')" }
            val name = line.substring(0, idx).trim()
            require(Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]+").matches(name)) { "Invalid header name: $name" }
            name to line.substring(idx + 1).trim()
        }
}
