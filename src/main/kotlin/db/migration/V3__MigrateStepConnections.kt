package db.migration

import com.nominori.helpdesk.connection.migration.StepConnectionMigrator
import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context

/** Moves credentials from per-step configs into reusable connections (see [StepConnectionMigrator]). */
@Suppress("ClassName")
class V3__MigrateStepConnections : BaseJavaMigration() {
    override fun migrate(context: Context) = StepConnectionMigrator.migrate(context.connection)
}
