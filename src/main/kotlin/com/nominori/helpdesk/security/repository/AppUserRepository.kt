package com.nominori.helpdesk.security.repository

import com.nominori.helpdesk.security.model.AppUser
import com.nominori.helpdesk.security.model.Role
import org.springframework.data.jpa.repository.JpaRepository

interface AppUserRepository : JpaRepository<AppUser, Long> {
    fun findByUsernameIgnoreCase(username: String): AppUser?
    fun existsByUsernameIgnoreCase(username: String): Boolean
    fun countByRoleAndEnabledTrue(role: Role): Long
}
