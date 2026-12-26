package com.nominori.helpdesk.pipeline.repository

import com.nominori.helpdesk.pipeline.model.PipelineStep
import com.nominori.helpdesk.pipeline.model.StepExecution
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface PipelineStepRepository : JpaRepository<PipelineStep, Long> {
    fun findByProjectIdOrderBySortOrderAsc(projectId: Long): List<PipelineStep>
    fun deleteByProjectId(projectId: Long)
    fun existsByConnectionId(connectionId: Long): Boolean

    @Query("select distinct s.pluginType from PipelineStep s where s.pluginType is not null")
    fun pluginTypes(): Set<String>
}

interface StepExecutionRepository : JpaRepository<StepExecution, Long> {
    fun findByReportIdOrderByStartedAtAsc(reportId: Long): List<StepExecution>
}
