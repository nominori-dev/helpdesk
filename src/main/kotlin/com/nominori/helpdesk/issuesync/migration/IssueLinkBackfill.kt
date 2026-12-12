package com.nominori.helpdesk.issuesync.migration

import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant

/**
 * One-off data migration (ADR-0006): issues created before issue links existed only left their URL in
 * `step_execution.result_url`. Each successful GitHub/GitLab step whose step still has a connection becomes a link
 * with an unknown state. URLs that do not parse are skipped.
 */
object IssueLinkBackfill {
    private val github = Regex("^https?://[^/]+/([^/]+/[^/]+)/issues/(\\d+)/?$")
    private val gitlab = Regex("^https?://[^/]+/(.+?)/(?:-/)?issues/(\\d+)/?$")

    /** `project` and issue number from an issue's web URL, or null when it does not look like one. */
    fun parse(type: String, url: String): Pair<String, Long>? {
        val m = when (type) {
            "GITHUB" -> github.find(url.trim())
            "GITLAB" -> gitlab.find(url.trim())
            else -> null
        } ?: return null
        return m.groupValues[1] to m.groupValues[2].toLong()
    }

    fun migrate(db: Connection) {
        data class Row(val reportId: Long, val connectionId: Long, val type: String, val url: String)

        val rows = mutableListOf<Row>()
        db.createStatement().use { st ->
            st.executeQuery(
                """
                SELECT se.report_id, ps.connection_id, se.step_type, se.result_url
                FROM step_execution se JOIN pipeline_step ps ON ps.id = se.step_id
                WHERE se.status = 'SUCCESS' AND se.step_type IN ('GITHUB', 'GITLAB')
                  AND se.result_url IS NOT NULL AND ps.connection_id IS NOT NULL
                ORDER BY se.id
                """.trimIndent()
            ).use { rs ->
                while (rs.next()) rows += Row(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4))
            }
        }
        val seen = HashSet<Triple<Long, String, Long>>()
        val now = Timestamp.from(Instant.now())
        db.prepareStatement(
            "INSERT INTO issue_link (report_id, connection_id, provider, external_project, external_number, url, " +
                "updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)"
        ).use { insert ->
            for (row in rows) {
                val (project, number) = parse(row.type, row.url) ?: continue
                if (!seen.add(Triple(row.connectionId, project.lowercase(), number))) continue
                insert.setLong(1, row.reportId)
                insert.setLong(2, row.connectionId)
                insert.setString(3, row.type)
                insert.setString(4, project)
                insert.setLong(5, number)
                insert.setString(6, row.url.take(500))
                insert.setTimestamp(7, now)
                insert.addBatch()
            }
            insert.executeBatch()
        }
    }
}
