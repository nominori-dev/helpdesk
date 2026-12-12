package com.nominori.helpdesk.issuesync.tracker

import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.provider.HttpSupport
import com.nominori.helpdesk.connection.provider.value
import com.nominori.helpdesk.issuesync.model.ExternalState
import com.nominori.helpdesk.report.dto.WorkflowStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * GitHub: `issues` webhook events signed with HMAC-SHA256 (`X-Hub-Signature-256`). "Closed as not planned" maps to
 * CLOSED and is set back the same way; any other close is RESOLVED.
 */
@Component
class GithubTracker(private val http: HttpSupport) : IssueTracker {
    override val type = ConnectionType.GITHUB

    override fun verify(headers: Headers, body: ByteArray, secret: String): Boolean {
        val given = headers["X-Hub-Signature-256"] ?: return false
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(), "HmacSHA256")) }
        val expected = "sha256=" + java.util.HexFormat.of().formatHex(mac.doFinal(body))
        return secureEquals(given.lowercase(), expected)
    }

    override fun parse(headers: Headers, body: ByteArray): IssueStateChange? {
        if (headers["X-GitHub-Event"] != "issues") return null
        val node = http.json.readTree(body)
        val number = node.path("issue").path("number").asLong(0)
        val repo = node.path("repository").path("full_name").asString("")
        if (number <= 0 || repo.isBlank()) return null
        return when (node.path("action").asString("")) {
            "closed" -> {
                val notPlanned = node.path("issue").path("state_reason").asString("") == "not_planned"
                IssueStateChange(
                    setOf(repo), number, ExternalState.CLOSED,
                    if (notPlanned) WorkflowStatus.CLOSED else WorkflowStatus.RESOLVED,
                )
            }
            "reopened" -> IssueStateChange(setOf(repo), number, ExternalState.OPEN, WorkflowStatus.OPEN)
            else -> null
        }
    }

    override fun setState(connection: Map<String, String>, project: String, number: Long, target: WorkflowStatus) {
        val body = when (target) {
            WorkflowStatus.RESOLVED -> mapOf("state" to "closed", "state_reason" to "completed")
            WorkflowStatus.CLOSED -> mapOf("state" to "closed", "state_reason" to "not_planned")
            else -> mapOf("state" to "open")
        }
        http.client.patch().uri("${base(connection)}/repos/$project/issues/$number")
            .headers { github(it, connection) }
            .contentType(MediaType.APPLICATION_JSON)
            .body(http.json.writeValueAsString(body))
            .retrieve().toBodilessEntity()
    }

    override fun registerHook(connection: Map<String, String>, project: String, url: String, secret: String) {
        require(REPO.matches(project)) { "Repository must look like owner/name" }
        val body = mapOf(
            "name" to "web", "active" to true, "events" to listOf("issues"),
            "config" to mapOf("url" to url, "content_type" to "json", "secret" to secret, "insecure_ssl" to "0"),
        )
        http.client.post().uri("${base(connection)}/repos/$project/hooks")
            .headers { github(it, connection) }
            .contentType(MediaType.APPLICATION_JSON)
            .body(http.json.writeValueAsString(body))
            .retrieve().toBodilessEntity()
    }

    private fun base(connection: Map<String, String>) =
        http.requireHttpUrl(connection.value("apiUrl", "https://api.github.com")).toString().trimEnd('/')

    private fun github(h: org.springframework.http.HttpHeaders, connection: Map<String, String>) {
        h.setBearerAuth(connection.value("token"))
        h.set("Accept", "application/vnd.github+json")
        h.set("X-GitHub-Api-Version", "2022-11-28")
    }

    private companion object {
        val REPO = Regex("[\\w.-]+/[\\w.-]+")
    }
}

/**
 * GitLab: "Issue Hook" events authenticated by the secret token (`X-Gitlab-Token`). GitLab has no close reason, so a
 * closed issue is RESOLVED.
 */
@Component
class GitlabTracker(private val http: HttpSupport) : IssueTracker {
    override val type = ConnectionType.GITLAB

    override fun verify(headers: Headers, body: ByteArray, secret: String): Boolean {
        val given = headers["X-Gitlab-Token"] ?: return false
        return secureEquals(given, secret)
    }

    override fun parse(headers: Headers, body: ByteArray): IssueStateChange? {
        if (headers["X-Gitlab-Event"] != "Issue Hook") return null
        val node = http.json.readTree(body)
        val attrs = node.path("object_attributes")
        val iid = attrs.path("iid").asLong(0)
        val projects = projectNames(node.path("project")) + attrs.path("project_id").asLong(0).let {
            if (it > 0) setOf(it.toString()) else emptySet()
        }
        if (iid <= 0 || projects.isEmpty()) return null
        return when (attrs.path("action").asString("")) {
            "close" -> IssueStateChange(projects, iid, ExternalState.CLOSED, WorkflowStatus.RESOLVED)
            "reopen" -> IssueStateChange(projects, iid, ExternalState.OPEN, WorkflowStatus.OPEN)
            else -> null
        }
    }

    override fun setState(connection: Map<String, String>, project: String, number: Long, target: WorkflowStatus) {
        val event = if (target.externalState() == ExternalState.CLOSED) "close" else "reopen"
        http.client.put().uri("${base(connection)}/api/v4/projects/{id}/issues/{iid}", project, number)
            .header("PRIVATE-TOKEN", connection.value("token"))
            .contentType(MediaType.APPLICATION_JSON)
            .body(http.json.writeValueAsString(mapOf("state_event" to event)))
            .retrieve().toBodilessEntity()
    }

    override fun registerHook(connection: Map<String, String>, project: String, url: String, secret: String) {
        require(project.isNotBlank()) { "Project ID or path is required" }
        val body = mapOf(
            "url" to url, "token" to secret, "issues_events" to true, "push_events" to false,
            "enable_ssl_verification" to true,
        )
        // The template variable is URL-encoded strictly, so "group/project" becomes group%2Fproject.
        http.client.post().uri("${base(connection)}/api/v4/projects/{id}/hooks", project)
            .header("PRIVATE-TOKEN", connection.value("token"))
            .contentType(MediaType.APPLICATION_JSON)
            .body(http.json.writeValueAsString(body))
            .retrieve().toBodilessEntity()
    }

    private fun base(connection: Map<String, String>) =
        http.requireHttpUrl(connection.value("baseUrl", "https://gitlab.com")).toString().trimEnd('/')

    private fun projectNames(project: JsonNode): Set<String> = buildSet {
        project.path("id").asLong(0).takeIf { it > 0 }?.let { add(it.toString()) }
        project.path("path_with_namespace").asString("").takeIf { it.isNotBlank() }?.let { add(it) }
    }
}
