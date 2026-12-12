package db.migration

import com.nominori.helpdesk.issuesync.migration.IssueLinkBackfill
import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context

/** Creates issue links for issues created before two-way status sync existed (see [IssueLinkBackfill]). */
@Suppress("ClassName")
class V11__Backfill_issue_links : BaseJavaMigration() {
    override fun migrate(context: Context) = IssueLinkBackfill.migrate(context.connection)
}
