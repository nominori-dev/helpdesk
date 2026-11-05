package com.nominori.helpdesk.security

import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class UserService(
    private val users: AppUserRepository,
    private val encoder: PasswordEncoder,
) : UserDetailsService {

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

    fun list(): List<AppUser> = users.findAll()

    @Transactional
    fun create(username: String, rawPassword: String, role: Role): AppUser {
        require(username.isNotBlank()) { "Username required" }
        require(!users.existsByUsernameIgnoreCase(username)) { "Username already exists" }
        requireStrong(rawPassword)
        return users.save(AppUser(username.trim(), encoder.encode(rawPassword)!!, role))
    }

    @Transactional
    fun changePassword(username: String, rawPassword: String) {
        requireStrong(rawPassword)
        val u = users.findByUsernameIgnoreCase(username) ?: error("Unknown user")
        u.passwordHash = encoder.encode(rawPassword)!!
    }

    @Transactional
    fun changeOwnPassword(username: String, currentPassword: String, newPassword: String) {
        val u = users.findByUsernameIgnoreCase(username) ?: error("Unknown user")
        require(encoder.matches(currentPassword, u.passwordHash)) { "Current password is incorrect" }
        requireStrong(newPassword)
        u.passwordHash = encoder.encode(newPassword)!!
    }

    @Transactional
    fun update(id: Long, role: Role, enabled: Boolean) {
        val u = users.findById(id).orElseThrow()
        val losesAdmin = u.role == Role.ADMIN && u.enabled && (role != Role.ADMIN || !enabled)
        require(!losesAdmin || users.countByRoleAndEnabledTrue(Role.ADMIN) > 1) {
            "Cannot remove the last active admin"
        }
        u.role = role
        u.enabled = enabled
    }

    @Transactional
    fun delete(id: Long) {
        val u = users.findById(id).orElseThrow()
        require(!(u.role == Role.ADMIN && u.enabled) || users.countByRoleAndEnabledTrue(Role.ADMIN) > 1) {
            "Cannot delete the last active admin"
        }
        users.delete(u)
    }

    private fun requireStrong(pw: String) =
        require(pw.length >= 10) { "Password must be at least 10 characters" }
}
