package db.migration

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context
import tools.jackson.databind.json.JsonMapper

/**
 * Moves the theme preferences (V5 `color_scheme`, `palette`) into the frontend-owned `ui_settings` JSON (ADR-0004)
 * as `theme` (system/light/dark) and `palette`, then drops the two columns. Written in Kotlin rather than SQL because
 * merging into existing JSON text has no portable SQL form across H2 and MySQL. Defaults are not written; keys the
 * user already has in `ui_settings` win.
 */
@Suppress("ClassName")
class V9__Theme_into_ui_settings : BaseJavaMigration() {

    override fun migrate(context: Context) {
        val connection = context.connection
        val mapper = JsonMapper.builder().build()
        val updates = mutableListOf<Pair<Long, String>>()

        connection.createStatement().use { st ->
            st.executeQuery("SELECT id, color_scheme, palette, ui_settings FROM app_user").use { rs ->
                while (rs.next()) {
                    val stored = rs.getString("ui_settings")
                    @Suppress("UNCHECKED_CAST")
                    val settings = if (stored.isNullOrBlank()) mutableMapOf()
                    else (mapper.readValue(stored, Map::class.java) as Map<String, Any?>).toMutableMap()
                    val theme = rs.getString("color_scheme")?.lowercase()
                    val palette = rs.getString("palette")
                    var changed = false
                    if (theme != null && theme != "system" && "theme" !in settings) { settings["theme"] = theme; changed = true }
                    if (palette != null && palette != "DEFAULT" && "palette" !in settings) { settings["palette"] = palette; changed = true }
                    if (changed) updates += rs.getLong("id") to mapper.writeValueAsString(settings)
                }
            }
        }

        connection.prepareStatement("UPDATE app_user SET ui_settings = ? WHERE id = ?").use { ps ->
            for ((id, json) in updates) {
                ps.setString(1, json)
                ps.setLong(2, id)
                ps.executeUpdate()
            }
        }

        connection.createStatement().use { st ->
            st.execute("ALTER TABLE app_user DROP COLUMN color_scheme")
            st.execute("ALTER TABLE app_user DROP COLUMN palette")
        }
    }
}
