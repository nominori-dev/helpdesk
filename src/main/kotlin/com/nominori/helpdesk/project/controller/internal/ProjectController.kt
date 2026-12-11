package com.nominori.helpdesk.project.controller.internal

import com.nominori.helpdesk.project.dto.IssuedKeyDto
import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.web.InternalApi
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class ProjectCreateRequest(@field:NotBlank @field:Size(max = 150) val name: String?)

/**
 * Projects for the admin frontend. Reading is open to every operator (report filters need the names);
 * changes are admin-only, like the Vaadin projects view. API keys are returned once, never their hashes.
 */
@RestController
@RequestMapping("${InternalApi.PREFIX}/projects")
class ProjectController(private val projects: ProjectService) {

    @GetMapping
    fun list(): List<ProjectDto> = projects.list()

    @GetMapping("/{id}")
    fun get(@PathVariable id: Long): ProjectDto = projects.get(id) ?: throw NoSuchElementException("Project not found")

    /** Creates a project; the response carries its API key, which is never shown again. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    fun create(@Valid @RequestBody req: ProjectCreateRequest): IssuedKeyDto = projects.create(req.name!!)

    /** Issues a new API key; the old one stops working immediately. */
    @PostMapping("/{id}/api-key")
    @PreAuthorize("hasRole('ADMIN')")
    fun rotateKey(@PathVariable id: Long): IssuedKeyDto = projects.rotateKey(id)

    /** Removes the project's pipeline and moves its reports to Default. The Default project cannot be deleted (400). */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    fun delete(@PathVariable id: Long) {
        projects.delete(id)
    }
}
