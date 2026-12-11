package com.nominori.helpdesk.report.service

import java.time.Instant

/** One pipeline step run, as shown in the report detail dialog. */
data class ReportExecutionDto(
    val startedAt: Instant,
    val step: String,
    val status: String,
    val resultUrl: String?,
    val message: String?,
)

/**
 * What the report UI needs from the pipeline, defined here so `report` does not depend on `pipeline`.
 * Implemented by the pipeline slice.
 */
interface ReportPipelineGateway {
    fun executions(reportId: Long): List<ReportExecutionDto>
    fun rerun(reportId: Long)
}
