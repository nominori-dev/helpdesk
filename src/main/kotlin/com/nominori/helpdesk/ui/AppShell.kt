package com.nominori.helpdesk.ui

import com.vaadin.flow.component.dependency.StyleSheet
import com.vaadin.flow.component.page.AppShellConfigurator
import com.vaadin.flow.component.page.ColorScheme
import com.vaadin.flow.theme.lumo.Lumo

/**
 * Loads Lumo plus the accent palettes (palettes.css). The initial color scheme follows the system;
 * a signed-in user's saved preference is applied by [ThemeSupport] once the main layout is attached.
 */
@StyleSheet(Lumo.STYLESHEET)
@StyleSheet("palettes.css")
@ColorScheme(ColorScheme.Value.SYSTEM)
class AppShell : AppShellConfigurator
