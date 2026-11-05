package com.nominori.helpdesk.security.service

import com.nominori.helpdesk.security.dto.UserPreferencesDto
import com.nominori.helpdesk.security.model.ColorPalette
import com.nominori.helpdesk.security.model.ColorSchemePreference
import com.nominori.helpdesk.security.model.Role
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@SpringBootTest
class UserPreferencesTests(@Autowired val users: UserService) {
    @Test
    fun `new users default to system scheme and default palette, and preferences persist`() {
        val name = "u-" + UUID.randomUUID().toString().take(8)
        users.create(name, "a-long-password-1", Role.USER)
        assertEquals(UserPreferencesDto(ColorSchemePreference.SYSTEM, ColorPalette.DEFAULT), users.preferences(name))

        users.updatePreferences(name, UserPreferencesDto(ColorSchemePreference.DARK, ColorPalette.OCEAN))
        assertEquals(UserPreferencesDto(ColorSchemePreference.DARK, ColorPalette.OCEAN), users.preferences(name))
    }

    @Test
    fun `unknown users get defaults and cannot save preferences`() {
        assertEquals(UserPreferencesDto(), users.preferences("nobody-" + UUID.randomUUID()))
        assertFailsWith<IllegalStateException> { users.updatePreferences("nobody-x", UserPreferencesDto()) }
    }
}
