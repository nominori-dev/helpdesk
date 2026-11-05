package com.nominori.helpdesk.project.service

import com.nominori.helpdesk.project.dto.IssuedKeyDto
import com.nominori.helpdesk.project.dto.ProjectDto

interface ProjectService {
    fun list(): List<ProjectDto>
    fun get(id: Long): ProjectDto?
    fun findByApiKey(key: String): ProjectDto?
    fun default(): ProjectDto
    fun findByName(name: String): ProjectDto?
    fun create(name: String, isDefault: Boolean = false): IssuedKeyDto
    fun rotateKey(id: Long): IssuedKeyDto

    /** Deleting a project removes its pipeline and moves its reports to the Default project for manual handling. */
    fun delete(id: Long)
}
