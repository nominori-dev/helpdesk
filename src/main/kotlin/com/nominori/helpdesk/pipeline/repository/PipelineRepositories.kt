package com.nominori.helpdesk.pipeline.repository

import com.nominori.helpdesk.pipeline.model.PipelineStep
import com.nominori.helpdesk.pipeline.model.StepExecution
import org.springframework.data.jpa.repository.JpaRepository

interface PipelineStepRepository : JpaRepository<PipelineStep, Long> {
    fun findByProjectIdOrderBySortOrderAsc(projectId: Long): List<PipelineStep>
    fun deleteByProjectId(projectId: Long)
    fun existsByConnectionId(connectionId: Long): Boolean
}

interface StepExecutionRepository : JpaRepository<StepExecution, Long> {
    fun findByReportIdOrderByStartedAtAsc(reportId: Long): List<StepExecution>
}
