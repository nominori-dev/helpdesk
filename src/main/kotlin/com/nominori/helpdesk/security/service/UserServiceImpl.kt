package com.nominori.helpdesk.security.service

import com.nominori.helpdesk.security.dto.CurrentUserDto
import com.nominori.helpdesk.security.dto.UserDto
import com.nominori.helpdesk.security.dto.UserPreferencesDto
import com.nominori.helpdesk.security.dto.preferences
import com.nominori.helpdesk.security.dto.toDto
import com.nominori.helpdesk.security.model.AppUser
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.repository.AppUserRepository
import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper

@Service
class UserServiceImpl(
    private val users: AppUserRepository,
    private val encoder: PasswordEncoder,
    private val json: JsonMapper,
) : UserService {

    @Transactional(readOnly = true)
    override fun loadUserByUsername(username: String): UserDetails {
        val u = users.findByUsernameIgnoreCase(username)
            ?: throw UsernameNotFoundException("Unknown user")
        return User.withUsername(u.username)
            .password(u.passwordHash)
            .roles(u.role.name)
            .disabled(!u.enabled)
            .build()
    }

    @Transactional(readOnly = true)
    override fun list(): List<UserDto> = users.findAll().sortedBy { it.username.lowercase() }.map { it.toDto() }

    @Transactional(readOnly = true)
    override fun findByUsername(username: String): UserDto? = users.findByUsernameIgnoreCase(username)?.toDto()

    override fun count(): Long = users.count()

    @Transactional
    override fun create(username: String, rawPassword: String, role: Role): UserDto {
        require(username.isNotBlank()) { "Username required" }
        require(!users.existsByUsernameIgnoreCase(username)) { "Username already exists" }
        requireStrong(rawPassword)
        return users.save(AppUser(username.trim(), encoder.encode(rawPassword)!!, role)).toDto()
    }

    @Transactional
    override fun changePassword(username: String, rawPassword: String) {
        requireStrong(rawPassword)
        val u = users.findByUsernameIgnoreCase(username) ?: error("Unknown user")
        u.passwordHash = encoder.encode(rawPassword)!!
    }

    @Transactional
    override fun changeOwnPassword(username: String, currentPassword: String, newPassword: String) {
        val u = users.findByUsernameIgnoreCase(username) ?: error("Unknown user")
        require(encoder.matches(currentPassword, u.passwordHash)) { "Current password is incorrect" }
        requireStrong(newPassword)
        u.passwordHash = encoder.encode(newPassword)!!
    }

    @Transactional
    override fun update(id: Long, role: Role, enabled: Boolean) {
        val u = users.findById(id).orElseThrow()
        val losesAdmin = u.role == Role.ADMIN && u.enabled && (role != Role.ADMIN || !enabled)
        require(!losesAdmin || users.countByRoleAndEnabledTrue(Role.ADMIN) > 1) {
            "Cannot remove the last active admin"
        }
        u.role = role
        u.enabled = enabled
    }

    @Transactional
    override fun delete(id: Long) {
        val u = users.findById(id).orElseThrow()
        require(!(u.role == Role.ADMIN && u.enabled) || users.countByRoleAndEnabledTrue(Role.ADMIN) > 1) {
            "Cannot delete the last active admin"
        }
        users.delete(u)
    }

    @Transactional(readOnly = true)
    override fun preferences(username: String): UserPreferencesDto =
        users.findByUsernameIgnoreCase(username)?.preferences() ?: UserPreferencesDto()

    @Transactional
    override fun updatePreferences(username: String, preferences: UserPreferencesDto) {
        val u = users.findByUsernameIgnoreCase(username) ?: error("Unknown user")
        u.colorScheme = preferences.colorScheme
        u.palette = preferences.palette
    }

    @Transactional(readOnly = true)
    override fun get(id: Long): UserDto = users.findById(id).orElseThrow().toDto()

    @Transactional
    override fun resetPassword(id: Long, rawPassword: String) {
        requireStrong(rawPassword)
        val u = users.findById(id).orElseThrow()
        u.passwordHash = encoder.encode(rawPassword)!!
    }

    @Transactional(readOnly = true)
    override fun currentUser(username: String): CurrentUserDto {
        val u = users.findByUsernameIgnoreCase(username) ?: throw NoSuchElementException("Unknown user")
        return CurrentUserDto(u.id!!, u.username, u.role, u.preferences(), readUiSettings(u.uiSettings))
    }

    @Transactional
    override fun replaceUiSettings(username: String, settings: Map<String, Any?>): Map<String, Any?> {
        val serialized = json.writeValueAsString(settings)
        require(serialized.toByteArray(Charsets.UTF_8).size <= UserService.MAX_UI_SETTINGS_BYTES) {
            "UI settings must not exceed ${UserService.MAX_UI_SETTINGS_BYTES} bytes"
        }
        val u = users.findByUsernameIgnoreCase(username) ?: throw NoSuchElementException("Unknown user")
        u.uiSettings = serialized
        return readUiSettings(serialized)
    }

    private fun readUiSettings(stored: String?): Map<String, Any?> =
        if (stored.isNullOrBlank()) emptyMap() else json.readValue(stored, uiSettingsType)

    private fun requireStrong(pw: String) =
        require(pw.length >= 10) { "Password must be at least 10 characters" }

    private companion object {
        val uiSettingsType = object : TypeReference<Map<String, Any?>>() {}
    }
}
