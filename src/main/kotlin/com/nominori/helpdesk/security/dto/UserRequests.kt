package com.nominori.helpdesk.security.dto

import com.nominori.helpdesk.security.model.ColorPalette
import com.nominori.helpdesk.security.model.ColorSchemePreference
import com.nominori.helpdesk.security.model.Role
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

/** Partial preferences update; null fields keep their current value. */
data class PreferencesPatchRequest(
    val colorScheme: ColorSchemePreference? = null,
    val palette: ColorPalette? = null,
)

data class ChangeOwnPasswordRequest(
    @field:NotBlank val currentPassword: String? = null,
    @field:NotBlank @field:Size(min = 10, message = "must be at least 10 characters") val newPassword: String? = null,
)

data class CreateUserRequest(
    @field:NotBlank @field:Size(max = 100) val username: String? = null,
    @field:NotBlank @field:Size(min = 10, message = "must be at least 10 characters") val password: String? = null,
    @field:NotNull val role: Role? = null,
)

/** Partial user update; null fields keep their current value. */
data class UserPatchRequest(val role: Role? = null, val enabled: Boolean? = null)

data class SetPasswordRequest(
    @field:NotBlank @field:Size(min = 10, message = "must be at least 10 characters") val password: String? = null,
)
