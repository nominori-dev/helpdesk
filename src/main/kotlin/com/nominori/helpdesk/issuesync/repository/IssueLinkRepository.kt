package com.nominori.helpdesk.issuesync.repository

import com.nominori.helpdesk.issuesync.model.IssueLink
import org.springframework.data.jpa.repository.JpaRepository

interface IssueLinkRepository : JpaRepository<IssueLink, Long> {
    fun findByReportIdOrderByIdAsc(reportId: Long): List<IssueLink>
    fun findByConnectionIdAndExternalNumber(connectionId: Long, externalNumber: Long): List<IssueLink>
    fun findByConnectionIdAndExternalProjectAndExternalNumber(
        connectionId: Long, externalProject: String, externalNumber: Long,
    ): IssueLink?
}
