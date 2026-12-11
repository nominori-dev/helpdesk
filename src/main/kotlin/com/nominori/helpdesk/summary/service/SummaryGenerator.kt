package com.nominori.helpdesk.summary.service

import com.nominori.helpdesk.summary.dto.SummaryInput

/** Builds the anonymised text that goes into issues and webhooks. */
interface SummaryGenerator {
    fun generate(r: SummaryInput): String
}
