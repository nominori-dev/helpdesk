package com.nominori.helpdesk.summary.dto

import java.time.Instant

/** What the summary generator needs to know about a report; keeps the summary slice free of report types. */
data class SummaryInput(
    val title: String,
    val severity: String,
    val appVersion: String?,
    val os: String?,
    val receivedAt: Instant,
    val description: String?,
    val reproSteps: String?,
    val stackTrace: String?,
    val metadata: String?,
)
