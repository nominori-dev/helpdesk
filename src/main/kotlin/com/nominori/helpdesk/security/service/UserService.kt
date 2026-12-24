package com.nominori.helpdesk.security.service

import com.nominori.helpdesk.security.dto.CurrentUserDto
import com.nominori.helpdesk.security.dto.UserDto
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

    /** User by id; throws [NoSuchElementException] when unknown. */
    fun get(id: Long): UserDto

    /** Admin password reset by id; throws [NoSuchElementException] when unknown. */
    fun resetPassword(id: Long, rawPassword: String)

    /** Profile and UI settings of a signed-in user; throws [NoSuchElementException] when unknown. */
    fun currentUser(username: String): CurrentUserDto

    /**
     * Replaces the opaque UI settings object (ADR-0004); rejects more than [MAX_UI_SETTINGS_BYTES] serialized. Keys in
     * [MANAGED_UI_SETTINGS] are ignored and kept as they are.
     */
    fun replaceUiSettings(username: String, settings: Map<String, Any?>): Map<String, Any?>

    /** The user's [MANAGED_UI_SETTINGS]; throws [NoSuchElementException] when the user is unknown. */
    fun managedUiSettings(username: String): Map<String, Any?>

    /** Changes the user's [MANAGED_UI_SETTINGS] while no one else can, and returns the new ones. */
    fun changeManagedUiSettings(username: String, change: (Map<String, Any?>) -> Map<String, Any?>): Map<String, Any?>

    companion object {
        /** UI layouts (ADR-0012): the selected one and the user's own. */
        const val LAYOUT_KEY = "layout"
        const val LAYOUTS_KEY = "layouts"

        /**
         * UI settings the backend validates and changes itself. They are not part of the object the frontend reads and
         * replaces, so a browser with old settings can never undo a layout an agent saved.
         */
        val MANAGED_UI_SETTINGS = setOf(LAYOUT_KEY, LAYOUTS_KEY)

        const val MAX_UI_SETTINGS_BYTES = 16 * 1024
    }
}
