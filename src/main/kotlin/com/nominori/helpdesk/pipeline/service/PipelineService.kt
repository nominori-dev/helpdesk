package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.pipeline.dto.StepDto
import com.nominori.helpdesk.pipeline.dto.StepExecutionDto
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.model.StepType

/** UI-facing operations on a project's pipeline. */
interface PipelineService {
    /** Per-step option fields of an action type (credentials are part of the connection). */
    fun fields(type: StepType): List<FieldSpec>

    fun list(projectId: Long): List<StepDto>
    /** One step; throws [NoSuchElementException] when unknown. */
    fun get(stepId: Long): StepDto
    fun save(req: StepSaveRequest): StepDto
    fun delete(stepId: Long)
    fun move(stepId: Long, delta: Int)
    fun setEnabled(stepId: Long, enabled: Boolean)

    /** Runs a single step against a sample report (real external call!). */
    fun test(req: StepSaveRequest): ActionResult

    fun rerun(reportId: Long)

    fun executions(reportId: Long): List<StepExecutionDto>
}
