package com.nominori.helpdesk.security.service

import com.nominori.helpdesk.security.dto.CurrentUserDto
import com.nominori.helpdesk.security.dto.UserDto
import com.nominori.helpdesk.security.dto.toDto
import com.nominori.helpdesk.security.event.PasswordChangedEvent
import com.nominori.helpdesk.security.model.AppUser
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.repository.AppUserRepository
import org.springframework.context.ApplicationEventPublisher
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
    private val publisher: ApplicationEventPublisher,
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
        setPassword(u, rawPassword)
    }

    @Transactional
    override fun changeOwnPassword(username: String, currentPassword: String, newPassword: String) {
        val u = users.findByUsernameIgnoreCase(username) ?: error("Unknown user")
        require(encoder.matches(currentPassword, u.passwordHash)) { "Current password is incorrect" }
        requireStrong(newPassword)
        setPassword(u, newPassword)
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
    override fun get(id: Long): UserDto = users.findById(id).orElseThrow().toDto()

    @Transactional
    override fun resetPassword(id: Long, rawPassword: String) {
        requireStrong(rawPassword)
        val u = users.findById(id).orElseThrow()
        setPassword(u, rawPassword)
    }

    @Transactional(readOnly = true)
    override fun currentUser(username: String): CurrentUserDto {
        val u = users.findByUsernameIgnoreCase(username) ?: throw NoSuchElementException("Unknown user")
        return CurrentUserDto(u.id!!, u.username, u.role, readUiSettings(u.uiSettings) - UserService.MANAGED_UI_SETTINGS)
    }

    @Transactional
    override fun replaceUiSettings(username: String, settings: Map<String, Any?>): Map<String, Any?> {
        val own = settings - UserService.MANAGED_UI_SETTINGS
        val serialized = json.writeValueAsString(own)
        require(serialized.toByteArray(Charsets.UTF_8).size <= UserService.MAX_UI_SETTINGS_BYTES) {
            "UI settings must not exceed ${UserService.MAX_UI_SETTINGS_BYTES} bytes"
        }
        val u = users.findForUpdate(username) ?: throw NoSuchElementException("Unknown user")
        u.uiSettings = json.writeValueAsString(own + readUiSettings(u.uiSettings).filterKeys { it in UserService.MANAGED_UI_SETTINGS })
        return readUiSettings(serialized)
    }

    @Transactional(readOnly = true)
    override fun managedUiSettings(username: String): Map<String, Any?> {
        val u = users.findByUsernameIgnoreCase(username) ?: throw NoSuchElementException("Unknown user")
        return readUiSettings(u.uiSettings).filterKeys { it in UserService.MANAGED_UI_SETTINGS }
    }

    @Transactional
    override fun changeManagedUiSettings(username: String, change: (Map<String, Any?>) -> Map<String, Any?>): Map<String, Any?> {
        val u = users.findForUpdate(username) ?: throw NoSuchElementException("Unknown user")
        val (managed, own) = readUiSettings(u.uiSettings).entries.partition { it.key in UserService.MANAGED_UI_SETTINGS }
        val changed = change(managed.associate { it.toPair() }).filterKeys { it in UserService.MANAGED_UI_SETTINGS }
        u.uiSettings = json.writeValueAsString(own.associate { it.toPair() } + changed)
        return readUiSettings(u.uiSettings).filterKeys { it in UserService.MANAGED_UI_SETTINGS }
    }

    private fun readUiSettings(stored: String?): Map<String, Any?> =
        if (stored.isNullOrBlank()) emptyMap() else json.readValue(stored, uiSettingsType)

    private fun setPassword(u: AppUser, rawPassword: String) {
        u.passwordHash = encoder.encode(rawPassword)!!
        publisher.publishEvent(PasswordChangedEvent(u.id!!))
    }

    private fun requireStrong(pw: String) =
        require(pw.length >= 10) { "Password must be at least 10 characters" }

    private companion object {
        val uiSettingsType = object : TypeReference<Map<String, Any?>>() {}
    }
}
