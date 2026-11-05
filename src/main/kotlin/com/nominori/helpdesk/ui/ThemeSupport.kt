package com.nominori.helpdesk.ui

import com.nominori.helpdesk.security.dto.UserPreferencesDto
import com.nominori.helpdesk.security.model.ColorSchemePreference
import com.vaadin.flow.component.UI
import com.vaadin.flow.component.page.ColorScheme

object ThemeSupport {
    /** Applies light/dark/system via Vaadin's color-scheme API and the accent palette via `data-palette`. */
    fun apply(ui: UI, prefs: UserPreferencesDto) {
        ui.page.setColorScheme(
            when (prefs.colorScheme) {
                ColorSchemePreference.LIGHT -> ColorScheme.Value.LIGHT
                ColorSchemePreference.DARK -> ColorScheme.Value.DARK
                ColorSchemePreference.SYSTEM -> ColorScheme.Value.SYSTEM
            }
        )
        ui.page.executeJs("document.documentElement.setAttribute('data-palette', \$0)", prefs.palette.name.lowercase())
    }
}
