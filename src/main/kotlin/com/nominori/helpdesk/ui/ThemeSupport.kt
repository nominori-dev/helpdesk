package com.nominori.helpdesk.ui

import com.vaadin.flow.component.UI

object ThemeSupport {
    /** Applies light/dark/system via Vaadin's color-scheme API and the accent palette via `data-palette`. */
    fun apply(ui: UI, theme: ThemeSelection) {
        ui.page.setColorScheme(theme.scheme)
        ui.page.executeJs("document.documentElement.setAttribute('data-palette', \$0)", theme.palette)
    }
}
