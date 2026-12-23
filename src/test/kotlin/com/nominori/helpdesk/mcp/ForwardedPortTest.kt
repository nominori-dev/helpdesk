package com.nominori.helpdesk.mcp

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertContains

/** The headers frontend/nginx/default.conf.template sends, against Tomcat configured as in production. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["server.forward-headers-strategy=native"])
class ForwardedPortTest(@param:LocalServerPort private val port: Int) {
    private fun metadata(vararg headers: String): String = HttpClient.newHttpClient().send(
        HttpRequest.newBuilder(URI.create("http://localhost:$port/.well-known/oauth-protected-resource/mcp")).headers(*headers).build(),
        HttpResponse.BodyHandlers.ofString(),
    ).body()

    @Test
    fun `agent urls keep the port the client used`() {
        assertContains(metadata("X-Forwarded-Proto", "http", "X-Forwarded-Port", "8090"), "\"http://localhost:8090/mcp\"")
        assertContains(metadata("X-Forwarded-Proto", "https"), "\"https://localhost/mcp\"")
    }
}
