package com.nominori.helpdesk.project.service

import com.nominori.helpdesk.project.dto.IssuedKeyDto
import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.dto.toDto
import com.nominori.helpdesk.project.event.ProjectDeletingEvent
import com.nominori.helpdesk.project.model.Project
import com.nominori.helpdesk.project.repository.ProjectRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ProjectServiceImpl(
    private val projects: ProjectRepository,
    private val publisher: ApplicationEventPublisher,
) : ProjectService {

    @Transactional(readOnly = true)
    override fun list(): List<ProjectDto> = projects.findAll().sortedBy { it.name.lowercase() }.map { it.toDto() }

    @Transactional(readOnly = true)
    override fun get(id: Long): ProjectDto? = projects.findById(id).orElse(null)?.toDto()

    @Transactional(readOnly = true)
    override fun findByApiKey(key: String): ProjectDto? = projects.findByApiKeyHash(ApiKeys.hash(key))?.toDto()

    @Transactional(readOnly = true)
    override fun default(): ProjectDto = (projects.findByIsDefaultTrue() ?: error("Default project missing")).toDto()

    @Transactional(readOnly = true)
    override fun findByName(name: String): ProjectDto? = projects.findByNameIgnoreCase(name.trim())?.toDto()

    @Transactional
    override fun create(name: String, isDefault: Boolean): IssuedKeyDto {
        val n = name.trim()
        require(n.isNotEmpty()) { "Project name required" }
        require(projects.findByNameIgnoreCase(n) == null) { "Project already exists" }
        val key = ApiKeys.generate()
        val p = projects.save(Project(n, isDefault, ApiKeys.hash(key)))
        return IssuedKeyDto(p.toDto(), key)
    }

    @Transactional
    override fun rotateKey(id: Long): IssuedKeyDto {
        val p = projects.findById(id).orElseThrow()
        val key = ApiKeys.generate()
        p.apiKeyHash = ApiKeys.hash(key)
        return IssuedKeyDto(p.toDto(), key)
    }

    @Transactional
    override fun delete(id: Long) {
        val p = projects.findById(id).orElseThrow()
        require(!p.isDefault) { "Default project cannot be deleted" }
        publisher.publishEvent(ProjectDeletingEvent(id))
        projects.delete(p)
    }
}
