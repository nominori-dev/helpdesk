package com.nominori.helpdesk.performance.model

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

/** A telemetry source being measured (ADR-0014). Times are epoch milliseconds. */
@Entity
@Table(name = "performance_collection")
class PerformanceCollection(
    /** Plain id so this slice does not depend on telemetry entities. */
    @Id @Column(name = "source_id")
    val sourceId: Long,
    @Column(name = "started_at", nullable = false)
    val startedAt: Long,
    @Column(name = "started_by", nullable = false)
    val startedBy: String,
)

/** A report's title and period. Its figures are never stored here; they come from Prometheus. */
@Entity
@Table(name = "performance_report")
class PerformanceReport(
    @Column(name = "source_id", nullable = false)
    val sourceId: Long,
    @Column(nullable = false)
    val title: String,
    @Column(name = "period_from", nullable = false)
    val from: Long,
    @Column(name = "period_to", nullable = false)
    val to: Long,
    @Column(name = "created_at", nullable = false)
    val createdAt: Long,
    @Column(name = "created_by", nullable = false)
    val createdBy: String,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
