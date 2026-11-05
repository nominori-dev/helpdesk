package com.nominori.helpdesk.summary.service

/** Scrubs sensitive values from free text before it can leave the system. */
interface Anonymizer {
    fun apply(text: String?): String
}
