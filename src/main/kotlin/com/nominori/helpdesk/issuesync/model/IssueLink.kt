package com.nominori.helpdesk.issuesync.model

import com.nominori.helpdesk.connection.model.ConnectionType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** Open/closed state of an external issue. */
enum class ExternalState { OPEN, CLOSED }

/**
 * An issue created in an external tracker for a report (ADR-0006). Report and connection are plain ids so this
 * slice does not depend on their entities; the database deletes links together with either.
 */
@Entity
@Table(name = "issue_link")
class IssueLink(
    @Column(name = "report_id", nullable = false)
    var reportId: Long,
    @Column(name = "connection_id", nullable = false)
    var connectionId: Long,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var provider: ConnectionType,
    /** GitHub `owner/repo`; GitLab numeric project id or `group/project` path. */
    @Column(name = "external_project", nullable = false)
    var externalProject: String,
    /** GitHub issue number or GitLab issue iid. */
    @Column(name = "external_number", nullable = false)
    var externalNumber: Long,
    var url: String? = null,
    /** Last known state (from a webhook or set by us); null when unknown. */
    @Enumerated(EnumType.STRING)
    @Column(name = "external_state")
    var externalState: ExternalState? = null,
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
