package com.nominori.helpdesk.performance.repository

import com.nominori.helpdesk.performance.model.PerformanceCollection
import com.nominori.helpdesk.performance.model.PerformanceReport
import org.springframework.data.jpa.repository.JpaRepository

interface PerformanceCollectionRepository : JpaRepository<PerformanceCollection, Long>

interface PerformanceReportRepository : JpaRepository<PerformanceReport, Long> {
    fun findAllByOrderByCreatedAtDescIdDesc(): List<PerformanceReport>

    fun countBySourceId(sourceId: Long): Long
}
