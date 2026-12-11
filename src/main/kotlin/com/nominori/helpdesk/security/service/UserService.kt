package com.nominori.helpdesk.security.service

import com.nominori.helpdesk.security.dto.CurrentUserDto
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

    /** User by id; throws [NoSuchElementException] when unknown. */
    fun get(id: Long): UserDto

    /** Admin password reset by id; throws [NoSuchElementException] when unknown. */
    fun resetPassword(id: Long, rawPassword: String)

    /** Profile, preferences and UI settings of a signed-in user; throws [NoSuchElementException] when unknown. */
    fun currentUser(username: String): CurrentUserDto

    /** Replaces the opaque UI settings object (ADR-0004); rejects more than [MAX_UI_SETTINGS_BYTES] serialized. */
    fun replaceUiSettings(username: String, settings: Map<String, Any?>): Map<String, Any?>

    companion object {
        const val MAX_UI_SETTINGS_BYTES = 16 * 1024
    }
}
