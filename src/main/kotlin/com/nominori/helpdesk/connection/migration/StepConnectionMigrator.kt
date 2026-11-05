package com.nominori.helpdesk.connection.migration

import tools.jackson.databind.json.JsonMapper
import java.sql.Connection
import java.sql.Statement

/**
 * One-off data migration: before connections existed every pipeline step carried its own credentials.
 * Each distinct credential set becomes a connection, and the step keeps only its own options.
 * Secret values are copied as-is (already encrypted with the same key), so nothing is decrypted here.
 */
object StepConnectionMigrator {
    private val json = JsonMapper.builder().build()

    private class Layout(val label: String, val connectionKeys: List<String>, val stepKeys: List<String>)

    private val layouts = mapOf(
        "GITHUB" to Layout("GitHub", listOf("token", "apiUrl"), listOf("repo", "labels")),
        "GITLAB" to Layout("GitLab", listOf("baseUrl", "token"), listOf("projectId", "labels")),
        "CUSTOM_HTTP" to Layout("Custom HTTP", listOf("url", "headers"), listOf("method", "body")),
    )

    fun migrate(db: Connection) {
        data class Row(val id: Long, val type: String, val config: String)

        val rows = mutableListOf<Row>()
        db.createStatement().use { st ->
            st.executeQuery("SELECT id, type, config FROM pipeline_step WHERE connection_id IS NULL ORDER BY id").use { rs ->
                while (rs.next()) rows += Row(rs.getLong(1), rs.getString(2), rs.getString(3))
            }
        }

        val created = HashMap<Pair<String, String>, Long>()
        val counters = HashMap<String, Int>()
        for (row in rows) {
            val layout = layouts[row.type] ?: continue
            val values = json.readTree(row.config).properties().associate { (k, v) -> k to v.asString("") }
            val connectionConfig = json.writeValueAsString(layout.connectionKeys.associateWith { values[it].orEmpty() })
            val stepConfig = json.writeValueAsString(layout.stepKeys.associateWith { values[it].orEmpty() })

            val connectionId = created.getOrPut(row.type to connectionConfig) {
                val n = counters.merge(row.type, 1, Int::plus)!!
                insertConnection(db, "${layout.label} (migrated $n)", row.type, connectionConfig)
            }
            db.prepareStatement("UPDATE pipeline_step SET config = ?, connection_id = ? WHERE id = ?").use {
                it.setString(1, stepConfig)
                it.setLong(2, connectionId)
                it.setLong(3, row.id)
                it.executeUpdate()
            }
        }
    }

    private fun insertConnection(db: Connection, name: String, type: String, config: String): Long =
        db.prepareStatement(
            "INSERT INTO connection (name, type, description, config) VALUES (?, ?, ?, ?)",
            Statement.RETURN_GENERATED_KEYS,
        ).use {
            it.setString(1, name)
            it.setString(2, type)
            it.setString(3, "Created automatically from existing pipeline steps")
            it.setString(4, config)
            it.executeUpdate()
            it.generatedKeys.use { keys -> keys.next(); keys.getLong(1) }
        }
}
