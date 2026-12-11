package com.nominori.helpdesk.web

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.web.server.LocalManagementPort
import org.springframework.boot.test.web.server.LocalServerPort
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Health and build info answer anonymously on the management port only, never on the public port. */
@SpringBootTest(webEnvironment = RANDOM_PORT, properties = ["management.server.port=0"])
class ManagementPortTest(
    @LocalServerPort val port: Int,
    @LocalManagementPort val managementPort: Int,
) {
    private val http = HttpClient.newHttpClient()
    private fun get(port: Int, path: String) =
        http.send(HttpRequest.newBuilder(URI("http://localhost:$port$path")).build(), HttpResponse.BodyHandlers.ofString())

    @Test
    fun `health and info are on the management port`() {
        val health = get(managementPort, "/actuator/health")
        assertEquals(200, health.statusCode(), "health: " + health.body())
        assertTrue(health.body().contains("\"UP\""), health.body())
        val info = get(managementPort, "/actuator/info")
        assertEquals(200, info.statusCode(), "info: " + info.body())
        assertTrue(info.body().contains("\"version\""), info.body())
    }

    @Test
    fun `the public port does not serve actuator`() {
        assertTrue(get(port, "/actuator/health").statusCode() in 400..499)
    }
}
