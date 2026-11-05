package com.nominori.helpdesk.connection.model

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

/** Kinds of external systems that can be connected. Add a value + a `ConnectionProvider` bean for a new one. */
enum class ConnectionType(val label: String) {
    GITHUB("GitHub"),
    GITLAB("GitLab"),
    CUSTOM_HTTP("Custom HTTP endpoint"),
}

/**
 * Reusable credentials/endpoint of an external system. Several connections of the same type may exist
 * (different token scopes, accounts, instances …) and pipeline steps pick one.
 */
@Entity
@Table(name = "connection")
class Connection(
    @Column(nullable = false, unique = true)
    var name: String = "",
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var type: ConnectionType = ConnectionType.GITHUB,
    var description: String? = null,
    /** JSON object of string values; secret fields are stored AES-GCM encrypted. */
    @Column(columnDefinition = "TEXT", nullable = false)
    var config: String = "{}",
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
