package com.nominori.helpdesk.connection.migration

import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StepConnectionMigratorTest {
    @Test
    fun `existing step credentials become deduplicated connections and steps keep only their options`() {
        DriverManager.getConnection("jdbc:h2:mem:migrator;MODE=MySQL;DATABASE_TO_LOWER=TRUE", "sa", "").use { db ->
            db.createStatement().use {
                it.execute(
                    "CREATE TABLE connection (id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(150) NOT NULL UNIQUE, " +
                        "type VARCHAR(30) NOT NULL, description VARCHAR(255), config TEXT NOT NULL)"
                )
                it.execute(
                    "CREATE TABLE pipeline_step (id BIGINT AUTO_INCREMENT PRIMARY KEY, type VARCHAR(20) NOT NULL, " +
                        "config TEXT NOT NULL, connection_id BIGINT)"
                )
            }
            fun step(type: String, config: String) = db.prepareStatement("INSERT INTO pipeline_step (type, config) VALUES (?, ?)").use {
                it.setString(1, type); it.setString(2, config); it.executeUpdate()
            }
            step("GITHUB", """{"repo":"o/a","token":"enc:AAA","labels":"bug","apiUrl":"https://api.github.com"}""")
            step("GITHUB", """{"repo":"o/b","token":"enc:AAA","labels":"","apiUrl":"https://api.github.com"}""")
            step("GITHUB", """{"repo":"o/c","token":"enc:BBB","labels":"","apiUrl":"https://api.github.com"}""")
            step("CUSTOM_HTTP", """{"url":"https://h/x","method":"PUT","headers":"enc:CCC","body":"{}"}""")

            StepConnectionMigrator.migrate(db)

            val connections = db.createStatement().use { st ->
                st.executeQuery("SELECT type, config FROM connection ORDER BY id").use { rs ->
                    generateSequence { if (rs.next()) rs.getString(1) to rs.getString(2) else null }.toList()
                }
            }
            assertEquals(3, connections.size, "same token -> one connection, different token -> another")
            assertEquals(listOf("GITHUB", "GITHUB", "CUSTOM_HTTP"), connections.map { it.first })
            assertTrue(connections[0].second.contains("enc:AAA") && !connections[0].second.contains("o/a"))

            val steps = db.createStatement().use { st ->
                st.executeQuery("SELECT config, connection_id FROM pipeline_step ORDER BY id").use { rs ->
                    generateSequence { if (rs.next()) rs.getString(1) to rs.getLong(2) else null }.toList()
                }
            }
            assertTrue(steps.all { it.second > 0 })
            assertEquals(steps[0].second, steps[1].second)
            assertTrue(steps[0].first.contains("o/a") && !steps[0].first.contains("token"))
            assertTrue(steps[3].first.contains("PUT") && !steps[3].first.contains("headers"))

            // idempotent: already migrated steps are left alone
            StepConnectionMigrator.migrate(db)
            assertEquals(3, db.createStatement().use { it.executeQuery("SELECT COUNT(*) FROM connection").use { rs -> rs.next(); rs.getInt(1) } })
        }
    }
}
