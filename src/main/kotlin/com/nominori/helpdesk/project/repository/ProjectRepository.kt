package com.nominori.helpdesk.project.repository

import com.nominori.helpdesk.project.model.Project
import org.springframework.data.jpa.repository.JpaRepository

interface ProjectRepository : JpaRepository<Project, Long> {
    fun findByNameIgnoreCase(name: String): Project?
    fun findByApiKeyHash(hash: String): Project?
    fun findByIsDefaultTrue(): Project?
}
