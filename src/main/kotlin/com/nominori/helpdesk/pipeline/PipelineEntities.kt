package com.nominori.helpdesk.pipeline

import com.nominori.helpdesk.project.Project
import com.nominori.helpdesk.report.BugReport
import com.nominori.helpdesk.report.Severity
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
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant

enum class StepType(val label: String) {
    GITHUB("GitHub issue"),
    GITLAB("GitLab issue"),
    CUSTOM_HTTP("Custom HTTP request"),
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
    /** JSON object of string values; secret fields are stored AES-GCM encrypted (see [StepConfigCodec]). */
    @Column(columnDefinition = "TEXT", nullable = false)
    var config: String = "{}",
    var enabled: Boolean = true,
    @Enumerated(EnumType.STRING)
    @Column(name = "min_severity")
    var minSeverity: Severity? = null,
    @Column(name = "stop_on_failure")
    var stopOnFailure: Boolean = false,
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

interface PipelineStepRepository : JpaRepository<PipelineStep, Long> {
    fun findByProjectIdOrderBySortOrderAsc(projectId: Long): List<PipelineStep>
    fun deleteByProjectId(projectId: Long)
}

interface StepExecutionRepository : JpaRepository<StepExecution, Long> {
    fun findByReportIdOrderByStartedAtAsc(reportId: Long): List<StepExecution>
}
