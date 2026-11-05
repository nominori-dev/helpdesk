package com.nominori.helpdesk.pipeline.model

import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.project.model.Project
import com.nominori.helpdesk.report.model.BugReport
import com.nominori.helpdesk.report.model.Severity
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

enum class StepType(val label: String, val connectionType: ConnectionType) {
    GITHUB("GitHub issue", ConnectionType.GITHUB),
    GITLAB("GitLab issue", ConnectionType.GITLAB),
    CUSTOM_HTTP("Custom HTTP request", ConnectionType.CUSTOM_HTTP),
}

enum class ExecStatus { SUCCESS, FAILED, SKIPPED }

@Entity
@Table(name = "pipeline_step")
class PipelineStep(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id")
    var project: Project,
    @Column(name = "sort_order", nullable = false)
    var sortOrder: Int = 0,
    @Enumerated(EnumType.STRING)
    var type: StepType = StepType.GITHUB,
    /** JSON object of per-step options (repository, labels, payload …). Credentials live in the connection. */
    @Column(columnDefinition = "TEXT", nullable = false)
    var config: String = "{}",
    var enabled: Boolean = true,
    @Enumerated(EnumType.STRING)
    @Column(name = "min_severity")
    var minSeverity: Severity? = null,
    @Column(name = "stop_on_failure")
    var stopOnFailure: Boolean = false,
    /** Connection to run against; a plain id so the pipeline slice does not depend on connection entities. */
    @Column(name = "connection_id")
    var connectionId: Long? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)

@Entity
@Table(name = "step_execution")
class StepExecution(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_id")
    var report: BugReport,
    @Column(name = "step_id")
    var stepId: Long? = null,
    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false)
    var stepType: StepType = StepType.CUSTOM_HTTP,
    @Enumerated(EnumType.STRING)
    var status: ExecStatus = ExecStatus.SUCCESS,
    @Column(name = "started_at", nullable = false)
    val startedAt: Instant = Instant.now(),
    @Column(name = "result_url")
    var resultUrl: String? = null,
    @Column(columnDefinition = "TEXT")
    var message: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
