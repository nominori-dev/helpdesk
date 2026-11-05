package com.nominori.helpdesk.security.dto

import com.nominori.helpdesk.security.model.AppUser
import com.nominori.helpdesk.security.model.ColorPalette
import com.nominori.helpdesk.security.model.ColorSchemePreference
import com.nominori.helpdesk.security.model.Role

data class UserDto(val id: Long, val username: String, val role: Role, val enabled: Boolean)

data class UserPreferencesDto(
    val colorScheme: ColorSchemePreference = ColorSchemePreference.SYSTEM,
    val palette: ColorPalette = ColorPalette.DEFAULT,
)

fun AppUser.toDto() = UserDto(id!!, username, role, enabled)
fun AppUser.preferences() = UserPreferencesDto(colorScheme, palette)
