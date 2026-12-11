package com.nominori.helpdesk.pipeline.controller.internal

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.pipeline.dto.StepDto
import com.nominori.helpdesk.pipeline.dto.StepEnabledRequest
import com.nominori.helpdesk.pipeline.dto.StepMoveRequest
import com.nominori.helpdesk.pipeline.dto.StepSaveRequest
import com.nominori.helpdesk.pipeline.dto.StepTestRequest
import com.nominori.helpdesk.pipeline.dto.StepTypeDto
import com.nominori.helpdesk.pipeline.dto.StepWriteRequest
import com.nominori.helpdesk.pipeline.model.StepType
import com.nominori.helpdesk.pipeline.service.PipelineService
import com.nominori.helpdesk.web.InternalApi
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** Pipeline editor of the admin frontend: action types, and a project's ordered steps. */
@RestController
@RequestMapping(InternalApi.PREFIX)
class PipelineStepController(private val pipeline: PipelineService) {

    @GetMapping("/step-types")
    fun stepTypes(): List<StepTypeDto> =
        StepType.entries.map { StepTypeDto(it, it.label, it.connectionType, pipeline.fields(it)) }

    /** Steps in execution order. */
    @GetMapping("/projects/{projectId}/steps")
    fun list(@PathVariable projectId: Long): List<StepDto> = pipeline.list(projectId)

    @PostMapping("/projects/{projectId}/steps")
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@PathVariable projectId: Long, @Valid @RequestBody req: StepWriteRequest): StepDto =
        pipeline.save(req.toSave(projectId, null))

    // PipelineService.save ignores projectId for an existing step (the step keeps its project); there is no
    // lookup of a step's project by id, so a placeholder is passed.
    @PutMapping("/steps/{id}")
    fun update(@PathVariable id: Long, @Valid @RequestBody req: StepWriteRequest): StepDto =
        pipeline.save(req.toSave(UNKNOWN_PROJECT, id))

    @DeleteMapping("/steps/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: Long) = pipeline.delete(id)

    /** Moves a step by [StepMoveRequest.delta] positions (negative = earlier); out-of-range moves are ignored. */
    @PostMapping("/steps/{id}/move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun move(@PathVariable id: Long, @Valid @RequestBody req: StepMoveRequest) = pipeline.move(id, req.delta!!)

    @PatchMapping("/steps/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun setEnabled(@PathVariable id: Long, @Valid @RequestBody req: StepEnabledRequest) =
        pipeline.setEnabled(id, req.enabled!!)

    /** Runs one unsaved step against a sample report. This calls the real external system (creates a real issue). */
    @PostMapping("/steps/test")
    fun test(@Valid @RequestBody req: StepTestRequest): ActionResult = pipeline.test(
        StepSaveRequest(req.projectId!!, null, req.type!!, req.connectionId!!, req.values),
    )

    private fun StepWriteRequest.toSave(projectId: Long, stepId: Long?) = StepSaveRequest(
        projectId, stepId, type!!, connectionId!!, values, minSeverity, stopOnFailure, enabled,
    )

    private companion object {
        const val UNKNOWN_PROJECT = 0L
    }
}
