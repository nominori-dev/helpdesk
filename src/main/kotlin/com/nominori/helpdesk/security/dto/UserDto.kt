package com.nominori.helpdesk.security.dto

import com.nominori.helpdesk.security.model.AppUser
import com.nominori.helpdesk.security.model.Role

data class UserDto(val id: Long, val username: String, val role: Role, val enabled: Boolean)

fun AppUser.toDto() = UserDto(id!!, username, role, enabled)

/**
 * The signed-in user as the frontend loads it at start (ADR-0004). `uiSettings` is `{}` when unset; the frontend keeps
 * its theme, accent palette and language there.
 */
data class CurrentUserDto(
    val id: Long,
    val username: String,
    val role: Role,
    val uiSettings: Map<String, Any?>,
)
