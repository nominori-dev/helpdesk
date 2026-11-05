package com.nominori.helpdesk.project

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository

@Entity
@Table(name = "project")
class Project(
    @Column(nullable = false, unique = true)
    var name: String = "",
    @Column(name = "is_default", nullable = false)
    var isDefault: Boolean = false,
    @Column(name = "api_key_hash", nullable = false)
    var apiKeyHash: String = "",
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)

interface ProjectRepository : JpaRepository<Project, Long> {
    fun findByNameIgnoreCase(name: String): Project?
    fun findByApiKeyHash(hash: String): Project?
    fun findByIsDefaultTrue(): Project?
}
