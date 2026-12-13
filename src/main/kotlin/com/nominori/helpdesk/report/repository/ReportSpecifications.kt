package com.nominori.helpdesk.report.repository

import com.nominori.helpdesk.project.model.Project
import com.nominori.helpdesk.report.dto.ReportFilter
import com.nominori.helpdesk.report.model.BugReport
import jakarta.persistence.criteria.Predicate
import org.springframework.data.jpa.domain.Specification

/** Criteria for the paged report list. */
object ReportSpecifications {
    private const val ESCAPE = '\\'

    fun matching(filter: ReportFilter): Specification<BugReport> = Specification { root, _, cb ->
        val predicates = mutableListOf<Predicate>()
        filter.projectId?.let { predicates += cb.equal(root.get<Project>("project").get<Long>("id"), it) }
        filter.projectIds?.let { predicates += root.get<Project>("project").get<Long>("id").`in`(it.ifEmpty { setOf(-1L) }) }
        filter.status?.let { predicates += cb.equal(root.get<Any>("status"), it) }
        filter.workflowStatus?.let { predicates += cb.equal(root.get<Any>("workflowStatus"), it) }
        filter.severity?.let { predicates += cb.equal(root.get<Any>("severity"), it) }
        filter.q?.trim()?.takeIf { it.isNotEmpty() }?.let { q ->
            val pattern = "%" + escapeLike(q.lowercase()) + "%"
            val matches = mutableListOf(
                cb.like(cb.lower(root.get("title")), pattern, ESCAPE),
                cb.like(cb.lower(root.get("description")), pattern, ESCAPE),
            )
            // "#42" or "42" also finds report 42, like the search box of the reports grid
            q.removePrefix("#").toLongOrNull()?.let { matches += cb.equal(root.get<Long>("id"), it) }
            predicates += cb.or(*matches.toTypedArray())
        }
        cb.and(*predicates.toTypedArray())
    }

    private fun escapeLike(s: String) = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
