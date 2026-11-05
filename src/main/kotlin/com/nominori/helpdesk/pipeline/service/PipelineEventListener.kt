package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.connection.event.ConnectionDeletingEvent
import com.nominori.helpdesk.pipeline.repository.PipelineStepRepository
import com.nominori.helpdesk.pipeline.repository.StepExecutionRepository
import com.nominori.helpdesk.project.event.ProjectDeletingEvent
import com.nominori.helpdesk.report.event.ReportDeletingEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/** Reacts to deletions in other slices so those slices need no knowledge of pipelines. */
@Component
class PipelineEventListener(
    private val steps: PipelineStepRepository,
    private val executions: StepExecutionRepository,
) {
    @EventListener
    fun onProjectDeleting(e: ProjectDeletingEvent) = steps.deleteByProjectId(e.projectId)

    @EventListener
    fun onReportDeleting(e: ReportDeletingEvent) =
        executions.deleteAll(executions.findByReportIdOrderByStartedAtAsc(e.reportId))

    @EventListener
    fun onConnectionDeleting(e: ConnectionDeletingEvent) {
        require(!steps.existsByConnectionId(e.connectionId)) {
            "This connection is used by pipeline steps; change or remove those steps first"
        }
    }
}
