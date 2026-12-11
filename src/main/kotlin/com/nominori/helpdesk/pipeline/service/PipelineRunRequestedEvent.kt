package com.nominori.helpdesk.pipeline.service

/**
 * Operator (or the startup sweep) asked to run a report's pipeline again. Published inside a transaction so it
 * is stored in the event publication registry and survives restarts, like `ReportAttachedEvent`.
 * Stored serialized: keep the class name and shape stable.
 */
data class PipelineRunRequestedEvent(val reportId: Long)
