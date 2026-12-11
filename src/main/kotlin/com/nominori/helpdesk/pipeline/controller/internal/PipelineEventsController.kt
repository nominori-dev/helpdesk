package com.nominori.helpdesk.pipeline.controller.internal

import com.nominori.helpdesk.pipeline.service.PipelineProgressService
import com.nominori.helpdesk.web.InternalApi
import io.swagger.v3.oas.annotations.Operation
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.time.Duration

/** Live pipeline progress for the admin frontend (ADR-0003), as Server-Sent Events. */
@RestController
@RequestMapping("${InternalApi.PREFIX}/pipeline")
class PipelineEventsController(
    private val progress: PipelineProgressService,
    @Value("\${helpdesk.pipeline.sse-timeout:30m}") private val timeout: Duration,
) {
    @Operation(
        summary = "Stream pipeline progress",
        description = "Server-Sent Events named `pipeline` with a PipelineProgressDto JSON payload, sent when a run " +
            "starts, a step finishes and a run ends. Optionally limited to one report. The stream closes after the " +
            "configured timeout; EventSource clients reconnect automatically.",
    )
    @GetMapping("/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun events(@RequestParam(required = false) reportId: Long?): SseEmitter {
        val emitter = SseEmitter(timeout.toMillis())
        // A failed send (client gone) throws, which unsubscribes the listener in the progress service.
        val subscription = progress.subscribe(reportId) { event ->
            try {
                emitter.send(SseEmitter.event().name("pipeline").data(event, MediaType.APPLICATION_JSON))
            } catch (e: Exception) {
                emitter.completeWithError(e)
                throw e
            }
        }
        emitter.onCompletion { subscription.close() }
        emitter.onError { subscription.close() }
        emitter.onTimeout {
            subscription.close()
            emitter.complete()
        }
        // Opens the stream right away so clients and proxies see a live connection before the first event.
        emitter.send(SseEmitter.event().comment("connected"))
        return emitter
    }
}
