package com.nominori.helpdesk.report

import com.nominori.helpdesk.project.Project
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

enum class Severity { LOW, MEDIUM, HIGH, CRITICAL }

enum class ReportStatus { NEW, PROCESSING, DONE, FAILED, MANUAL }

@Entity
@Table(name = "bug_report")
class BugReport(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id")
    var project: Project,
    @Column(name = "original_project_name")
    var originalProjectName: String? = null,
    @Column(name = "received_at", nullable = false)
    val receivedAt: Instant = Instant.now(),
    @Column(nullable = false)
    var title: String = "",
    @Column(columnDefinition = "TEXT")
    var description: String? = null,
    @Enumerated(EnumType.STRING)
    var severity: Severity = Severity.MEDIUM,
    @Column(name = "app_version")
    var appVersion: String? = null,
    var os: String? = null,
    @Column(name = "stack_trace", columnDefinition = "TEXT")
    var stackTrace: String? = null,
    @Column(name = "repro_steps", columnDefinition = "TEXT")
    var reproSteps: String? = null,
    @Column(columnDefinition = "TEXT")
    var metadata: String? = null,
    @Enumerated(EnumType.STRING)
    var status: ReportStatus = ReportStatus.NEW,
    @Column(name = "summary_markdown", columnDefinition = "TEXT")
    var summaryMarkdown: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)

interface BugReportRepository : JpaRepository<BugReport, Long> {
    @Query("select r from BugReport r join fetch r.project where r.id = :id")
    fun findWithProject(@Param("id") id: Long): BugReport?

    @Query("select r from BugReport r join fetch r.project order by r.receivedAt desc, r.id desc")
    fun findRecent(pageable: Pageable): List<BugReport>

    @Transactional
    @Modifying
    @Query("update BugReport r set r.status = :status where r.id = :id")
    fun updateStatus(@Param("id") id: Long, @Param("status") status: ReportStatus): Int

    @Modifying
    @Query("update BugReport r set r.project = :to, r.status = :status where r.project = :from")
    fun moveAll(@Param("from") from: Project, @Param("to") to: Project, @Param("status") status: ReportStatus): Int
}
