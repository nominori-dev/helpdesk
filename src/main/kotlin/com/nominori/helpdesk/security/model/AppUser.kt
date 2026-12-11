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
    /** Opaque JSON object owned by the frontend (ADR-0004: theme, palette, language ...); null means none saved yet. */
    @Column(name = "ui_settings", columnDefinition = "TEXT")
    var uiSettings: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
