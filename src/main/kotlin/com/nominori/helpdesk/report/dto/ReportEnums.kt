package com.nominori.helpdesk.report.dto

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

enum class ReportSource { API, MANUAL, AGENT, PLUGIN }
