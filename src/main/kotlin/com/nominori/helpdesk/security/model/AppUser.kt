package com.nominori.helpdesk.security.model

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

enum class Role { ADMIN, USER }

/** Light/dark preference; SYSTEM follows the operating system / browser setting. */
enum class ColorSchemePreference(val label: String) {
    SYSTEM("Follow system"),
    LIGHT("Light"),
    DARK("Dark"),
}

/** Accent color palettes; the admin frontend maps each to its swatch colour (frontend/src/lib/theme.tsx). */
enum class ColorPalette(val label: String, val swatch: String) {
    DEFAULT("YouTrack blue", "#1a6dff"),
    OCEAN("Ocean", "#00838f"),
    FOREST("Forest", "#2e7d32"),
    SUNSET("Sunset", "#e65100"),
    ROSE("Rose", "#c2185b"),
    PURPLE("Purple", "#6a1b9a"),
    SLATE("Slate", "#455a64"),
}

@Entity
@Table(name = "app_user")
class AppUser(
    @Column(nullable = false, unique = true)
    var username: String = "",
    @Column(name = "password_hash", nullable = false)
    var passwordHash: String = "",
    @Enumerated(EnumType.STRING)
    var role: Role = Role.USER,
    var enabled: Boolean = true,
    @Enumerated(EnumType.STRING)
    @Column(name = "color_scheme", nullable = false)
    var colorScheme: ColorSchemePreference = ColorSchemePreference.SYSTEM,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var palette: ColorPalette = ColorPalette.DEFAULT,
    /** Opaque JSON object owned by the frontend (ADR-0004); null means no settings saved yet. */
    @Column(name = "ui_settings", columnDefinition = "TEXT")
    var uiSettings: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
