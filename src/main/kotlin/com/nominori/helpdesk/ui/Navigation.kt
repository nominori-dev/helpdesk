package com.nominori.helpdesk.ui

import com.vaadin.flow.component.Component
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.page.ColorScheme

/** One side-nav entry. Slices contribute their own, so the shell never depends on a feature slice. */
data class NavEntry(
    val label: String,
    val target: Class<out Component>,
    val icon: VaadinIcon,
    val color: String,
    val order: Int,
    val adminOnly: Boolean = false,
)

/** Implemented as a Spring bean by each slice that has views; [MainLayout] renders all of them sorted by order. */
fun interface NavContributor {
    fun entries(): List<NavEntry>
}

/** Resolved theme for the current browser tab. */
data class ThemeSelection(val scheme: ColorScheme.Value, val palette: String)

/** Supplies a user's theme to the shell; implemented by the slice that stores preferences. */
fun interface ThemeProvider {
    fun themeFor(username: String): ThemeSelection
}
