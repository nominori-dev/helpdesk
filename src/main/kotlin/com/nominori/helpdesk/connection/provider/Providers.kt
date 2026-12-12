package com.nominori.helpdesk.connection.provider

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.model.ConnectionType
import org.springframework.stereotype.Component

/**
 * Connection field holding the shared secret of the issue webhook. When set, issue status is synced both ways
 * (ADR-0006); blank means status sync is off for the connection.
 */
const val WEBHOOK_SECRET = "webhookSecret"

@Component
class GithubConnectionProvider(private val http: HttpSupport) : ConnectionProvider {
    override val type = ConnectionType.GITHUB
    override val fields = listOf(
        FieldSpec("token", "Access token", secret = true, placeholder = "Fine-grained PAT with Issues: write"),
        FieldSpec(
            "apiUrl", "API URL", required = false, default = "https://api.github.com",
            placeholder = "GitHub Enterprise: https://ghe.example.com/api/v3"
        ),
        FieldSpec(
            WEBHOOK_SECRET, "Webhook secret (status sync)", secret = true, required = false,
            placeholder = "Set to sync issue status both ways; the webhook must use the same secret"
        ),
    )

    override fun summary(values: Map<String, String>) = values.value("apiUrl", "https://api.github.com")

    override fun test(values: Map<String, String>): ActionResult = http.run {
        val base = http.requireHttpUrl(values.value("apiUrl", "https://api.github.com")).toString().trimEnd('/')
        val response = http.client.get().uri("$base/user")
            .header("Authorization", "Bearer ${values.value("token")}")
            .header("Accept", "application/vnd.github+json")
            .retrieve().body(String::class.java).orEmpty()
        ActionResult(true, "Authenticated as ${http.json.readTree(response).path("login").asString("?")}")
    }
}

@Component
class GitlabConnectionProvider(private val http: HttpSupport) : ConnectionProvider {
    override val type = ConnectionType.GITLAB
    override val fields = listOf(
        FieldSpec("baseUrl", "GitLab URL", default = "https://gitlab.com"),
        FieldSpec("token", "Access token", secret = true, placeholder = "Personal/project access token with api scope"),
        FieldSpec(
            WEBHOOK_SECRET, "Webhook secret (status sync)", secret = true, required = false,
            placeholder = "Set to sync issue status both ways; the webhook must use the same secret"
        ),
    )

    override fun summary(values: Map<String, String>) = values.value("baseUrl", "https://gitlab.com")

    override fun test(values: Map<String, String>): ActionResult = http.run {
        val base = http.requireHttpUrl(values.value("baseUrl", "https://gitlab.com")).toString().trimEnd('/')
        val response = http.client.get().uri("$base/api/v4/personal_access_tokens/self")
            .header("PRIVATE-TOKEN", values.value("token"))
            .retrieve().body(String::class.java).orEmpty()
        val node = http.json.readTree(response)
        ActionResult(true, "Token \"${node.path("name").asString("?")}\" scopes: ${node.path("scopes")}")
    }
}

@Component
class CustomHttpConnectionProvider(private val http: HttpSupport) : ConnectionProvider {
    override val type = ConnectionType.CUSTOM_HTTP
    override val fields = listOf(
        FieldSpec("url", "URL", placeholder = "https://example.com/hooks/bugs"),
        FieldSpec(
            "headers", "Headers (one per line, Name: value)", secret = true, required = false, multiline = true,
            placeholder = "Authorization: Bearer abc123"
        ),
    )

    override fun summary(values: Map<String, String>) = values.value("url")

    /** No request is sent: an arbitrary endpoint may have side effects. Only the configuration is validated. */
    override fun test(values: Map<String, String>): ActionResult = try {
        http.requireHttpUrl(values.value("url"))
        http.parseHeaders(values["headers"])
        ActionResult(true, "Configuration is valid (no request is sent to custom endpoints)")
    } catch (e: IllegalArgumentException) {
        ActionResult(false, e.message ?: "Invalid configuration")
    }
}
