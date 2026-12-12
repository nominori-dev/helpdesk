package com.nominori.helpdesk.ssh.model

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** A server admins may open a web terminal to (ADR-0009). Terminals reach configured hosts only. */
@Entity
@Table(name = "ssh_host")
class SshHost(
    @Column(nullable = false)
    var name: String,
    @Column(nullable = false)
    var host: String,
    @Column(nullable = false)
    var port: Int = 22,
    @Column(name = "default_user", nullable = false)
    var defaultUser: String,
    /** `SHA256:…` of the server's host key, set when an admin accepts it on first connect; null: not trusted yet. */
    @Column(name = "host_key_fingerprint")
    var hostKeyFingerprint: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)

/** One terminal session: who, where, when, how it ended. Never its content. */
@Entity
@Table(name = "ssh_session_log")
class SshSessionLog(
    @Column(nullable = false)
    val username: String,
    @Column(name = "host_id")
    val hostId: Long?,
    @Column(name = "host_name", nullable = false)
    val hostName: String,
    @Column(name = "remote_user", nullable = false)
    val remoteUser: String,
    @Column(name = "client_ip")
    val clientIp: String?,
    @Column(name = "started_at", nullable = false)
    val startedAt: Instant,
    @Column(name = "ended_at")
    var endedAt: Instant? = null,
    @Column
    var outcome: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
