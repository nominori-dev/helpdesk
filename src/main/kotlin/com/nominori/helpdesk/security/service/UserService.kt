package com.nominori.helpdesk.security.service

import com.nominori.helpdesk.security.dto.UserDto
import com.nominori.helpdesk.security.dto.UserPreferencesDto
import com.nominori.helpdesk.security.model.Role
import org.springframework.security.core.userdetails.UserDetailsService

interface UserService : UserDetailsService {
    fun list(): List<UserDto>
    fun findByUsername(username: String): UserDto?
    fun create(username: String, rawPassword: String, role: Role): UserDto
    fun changePassword(username: String, rawPassword: String)
    fun changeOwnPassword(username: String, currentPassword: String, newPassword: String)
    fun update(id: Long, role: Role, enabled: Boolean)
    fun delete(id: Long)
    fun count(): Long

    /** Theme preferences of a user; defaults when the user is unknown (e.g. API principals). */
    fun preferences(username: String): UserPreferencesDto
    fun updatePreferences(username: String, preferences: UserPreferencesDto)
}
