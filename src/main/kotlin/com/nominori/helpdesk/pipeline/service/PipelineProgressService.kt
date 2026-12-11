package com.nominori.helpdesk.pipeline.service

import com.nominori.helpdesk.pipeline.dto.PipelineProgressDto

/** Live pipeline progress for the internal API's SSE stream. */
interface PipelineProgressService {
    /**
     * Calls [listener] for every progress event of report [reportId], or of all reports when it is null.
     * A listener that throws is unsubscribed. Close the returned handle to unsubscribe.
     */
    fun subscribe(reportId: Long?, listener: (PipelineProgressDto) -> Unit): AutoCloseable
}
