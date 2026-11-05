package com.nominori.helpdesk.summary.service

import com.nominori.helpdesk.report.model.BugReport

/** Builds the anonymised text that goes into issues and webhooks. */
interface SummaryGenerator {
    fun generate(r: BugReport): String
}
