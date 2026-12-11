package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.report.service.ReportExecutionDto
import com.nominori.helpdesk.report.service.ReportPipelineGateway
import org.springframework.stereotype.Component

/** Serves the report UI's pipeline needs without `report` depending on `pipeline`. */
@Component
class PipelineReportGateway(private val pipeline: PipelineService) : ReportPipelineGateway {
    override fun executions(reportId: Long): List<ReportExecutionDto> =
        pipeline.executions(reportId).map {
            ReportExecutionDto(it.startedAt, it.stepType.label, it.status.name, it.resultUrl, it.message)
        }

    override fun rerun(reportId: Long) = pipeline.rerun(reportId)
}
