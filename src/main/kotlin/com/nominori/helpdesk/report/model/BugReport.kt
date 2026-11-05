package com.nominori.helpdesk.report.model

import com.nominori.helpdesk.project.model.Project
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
import java.time.Instant

enum class Severity { LOW, MEDIUM, HIGH, CRITICAL }

/** Technical state of the automatic pipeline run. */
enum class ReportStatus { NEW, PROCESSING, DONE, FAILED, MANUAL }

/** Human workflow state, shown as kanban columns. Independent of [ReportStatus]. */
enum class WorkflowStatus(val label: String) {
    OPEN("Open"),
    IN_PROGRESS("In progress"),
    RESOLVED("Resolved"),
    CLOSED("Closed"),
}

enum class ReportSource { API, MANUAL }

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
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var source: ReportSource = ReportSource.API,
    @Enumerated(EnumType.STRING)
    @Column(name = "workflow_status", nullable = false)
    var workflowStatus: WorkflowStatus = WorkflowStatus.OPEN,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
