package com.nominori.helpdesk.security.migration

import org.flywaydb.core.Flyway
import tools.jackson.databind.json.JsonMapper
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** V9 moves `color_scheme` / `palette` into `ui_settings` and drops the columns, on the real migration chain. */
class ThemeIntoUiSettingsMigrationTest {
    private val url = "jdbc:h2:mem:v9;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
    private fun flyway(target: String) =
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").target(target).load()

    @Test
    fun `theme columns move into ui settings without overwriting saved keys`() {
        flyway("8").migrate()
        DriverManager.getConnection(url, "sa", "").use { db ->
            fun user(name: String, scheme: String, palette: String, ui: String?) =
                db.prepareStatement(
                    "INSERT INTO app_user (username, password_hash, role, enabled, color_scheme, palette, ui_settings) " +
                        "VALUES (?, 'x', 'USER', TRUE, ?, ?, ?)"
                ).use {
                    it.setString(1, name); it.setString(2, scheme); it.setString(3, palette); it.setString(4, ui)
                    it.executeUpdate()
                }
            user("defaults", "SYSTEM", "DEFAULT", null)
            user("dark", "DARK", "OCEAN", null)
            user("merged", "LIGHT", "ROSE", """{"language":"pl","palette":"SLATE"}""")
        }

        flyway("9").migrate()

        DriverManager.getConnection(url, "sa", "").use { db ->
            val json = JsonMapper.builder().build()
            val rows = db.createStatement().use { st ->
                st.executeQuery("SELECT username, ui_settings FROM app_user").use { rs ->
                    generateSequence { if (rs.next()) rs.getString(1) to rs.getString(2) else null }.toMap()
                }
            }
            assertEquals(null, rows["defaults"], "defaults are not written")
            assertEquals(mapOf("theme" to "dark", "palette" to "OCEAN"), json.readValue(rows["dark"], Map::class.java))
            assertEquals(
                mapOf("language" to "pl", "palette" to "SLATE", "theme" to "light"),
                json.readValue(rows["merged"], Map::class.java),
                "keys already in ui_settings win",
            )
            val columns = db.metaData.getColumns(null, null, "app_user", null).use { rs ->
                generateSequence { if (rs.next()) rs.getString("COLUMN_NAME").lowercase() else null }.toSet()
            }
            assertFalse("color_scheme" in columns || "palette" in columns, columns.toString())
        }
    }
}
