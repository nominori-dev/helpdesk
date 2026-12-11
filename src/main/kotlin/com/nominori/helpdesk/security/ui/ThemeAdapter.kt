package com.nominori.helpdesk.security.ui

import com.nominori.helpdesk.security.dto.UserPreferencesDto
import com.nominori.helpdesk.security.model.ColorSchemePreference
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.ui.ThemeProvider
import com.nominori.helpdesk.ui.ThemeSelection
import com.vaadin.flow.component.page.ColorScheme
import org.springframework.stereotype.Component

fun UserPreferencesDto.toTheme() = ThemeSelection(
    when (colorScheme) {
        ColorSchemePreference.LIGHT -> ColorScheme.Value.LIGHT
        ColorSchemePreference.DARK -> ColorScheme.Value.DARK
        ColorSchemePreference.SYSTEM -> ColorScheme.Value.SYSTEM
    },
    palette.name.lowercase(),
)

/** Feeds the shell with the logged-in user's stored theme preferences. */
@Component
class UserThemeProvider(private val users: UserService) : ThemeProvider {
    override fun themeFor(username: String) = users.preferences(username).toTheme()
}
