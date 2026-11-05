package com.nominori.helpdesk.connection.service

import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.repository.ConnectionRepository
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.project.service.ProjectService
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
class ConnectionServiceTests(
    @Autowired val connections: ConnectionService,
    @Autowired val repo: ConnectionRepository,
    @Autowired val pipeline: PipelineService,
    @Autowired val projects: ProjectService,
) {
    private fun unique(prefix: String) = prefix + "-" + UUID.randomUUID().toString().take(8)

    private fun github(name: String = unique("gh"), token: String = "ghp_secret_value") = connections.save(
        ConnectionSaveRequest(null, name, ConnectionType.GITHUB, "scope: issues", mapOf("token" to token))
    )

    @Test
    fun `secrets are encrypted at rest, masked in dto and blank keeps stored secret`() {
        val saved = github()
        val stored = repo.findById(saved.id).get().config
        assertFalse(stored.contains("ghp_secret_value"))
        assertTrue(stored.contains("enc:"))
        assertEquals("", saved.values["token"])
        assertEquals("ghp_secret_value", connections.resolve(saved.id)["token"])

        connections.save(ConnectionSaveRequest(saved.id, saved.name + "-renamed", saved.type, null, mapOf("token" to "")))
        assertEquals("ghp_secret_value", connections.resolve(saved.id)["token"])
        connections.save(ConnectionSaveRequest(saved.id, saved.name + "-renamed", saved.type, null, mapOf("token" to "new")))
        assertEquals("new", connections.resolve(saved.id)["token"])
    }

    @Test
    fun `several connections of the same type can coexist but names are unique`() {
        val a = github()
        val b = github()
        assertTrue(connections.list(ConnectionType.GITHUB).map { it.id }.containsAll(listOf(a.id, b.id)))
        assertFailsWith<IllegalArgumentException> { github(name = a.name.uppercase()) }
    }

    @Test
    fun `required fields are validated`() {
        assertFailsWith<IllegalArgumentException> {
            connections.save(ConnectionSaveRequest(null, unique("x"), ConnectionType.GITHUB, null, mapOf("token" to "")))
        }
        assertFailsWith<IllegalArgumentException> {
            connections.save(ConnectionSaveRequest(null, " ", ConnectionType.GITHUB, null, mapOf("token" to "t")))
        }
    }

    @Test
    fun `connection in use by a step cannot be deleted until the step is removed`() {
        val project = projects.create(unique("conn-proj")).project
        val conn = github()
        val step = pipeline.save(
            StepSaveRequest(project.id, null, StepType.GITHUB, conn.id, mapOf("repo" to "o/r"))
        )
        assertFailsWith<IllegalArgumentException> { connections.delete(conn.id) }
        assertNotNull(connections.get(conn.id))

        pipeline.delete(step.id)
        connections.delete(conn.id)
        assertNull(connections.get(conn.id))
    }

    @Test
    fun `step needs a connection of the matching type`() {
        val project = projects.create(unique("conn-proj")).project
        val gitlab = connections.save(
            ConnectionSaveRequest(null, unique("gl"), ConnectionType.GITLAB, null, mapOf("baseUrl" to "https://gitlab.com", "token" to "t"))
        )
        assertFailsWith<IllegalArgumentException> {
            pipeline.save(StepSaveRequest(project.id, null, StepType.GITHUB, gitlab.id, mapOf("repo" to "o/r")))
        }
        assertFailsWith<IllegalArgumentException> {
            pipeline.save(StepSaveRequest(project.id, null, StepType.GITHUB, null, mapOf("repo" to "o/r")))
        }
    }
}
