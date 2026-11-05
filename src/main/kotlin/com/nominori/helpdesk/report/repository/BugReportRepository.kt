package com.nominori.helpdesk.report.repository

import com.nominori.helpdesk.project.model.Project
import com.nominori.helpdesk.report.model.BugReport
import com.nominori.helpdesk.report.model.ReportStatus
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional

interface BugReportRepository : JpaRepository<BugReport, Long> {
    @Query("select r from BugReport r join fetch r.project where r.id = :id")
    fun findWithProject(@Param("id") id: Long): BugReport?

    @Query("select r from BugReport r join fetch r.project order by r.receivedAt desc, r.id desc")
    fun findRecent(pageable: Pageable): List<BugReport>

    @Query(
        "select r from BugReport r join fetch r.project where r.project.id = :projectId " +
            "order by r.receivedAt desc, r.id desc"
    )
    fun findRecentByProject(@Param("projectId") projectId: Long, pageable: Pageable): List<BugReport>

    @Transactional
    @Modifying
    @Query("update BugReport r set r.status = :status where r.id = :id")
    fun updateStatus(@Param("id") id: Long, @Param("status") status: ReportStatus): Int

    @Modifying
    @Query("update BugReport r set r.project = :to, r.status = :status where r.project = :from")
    fun moveAll(@Param("from") from: Project, @Param("to") to: Project, @Param("status") status: ReportStatus): Int
}
