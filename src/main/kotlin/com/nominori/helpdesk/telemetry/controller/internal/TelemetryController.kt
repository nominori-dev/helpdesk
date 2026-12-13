package com.nominori.helpdesk.telemetry.controller.internal

import com.nominori.helpdesk.telemetry.dto.DashboardSaveRequest
import com.nominori.helpdesk.telemetry.dto.LiveSessionDto
import com.nominori.helpdesk.telemetry.dto.LiveSessionRequest
import com.nominori.helpdesk.telemetry.dto.MonitorStatusDto
import com.nominori.helpdesk.telemetry.dto.MonitoringRequest
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceDto
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaveRequest
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaved
import com.nominori.helpdesk.telemetry.live.LiveSessions
import com.nominori.helpdesk.telemetry.live.TooManySessionsException
import com.nominori.helpdesk.telemetry.service.TelemetryService
import com.nominori.helpdesk.telemetry.service.ViewTokenException
import com.nominori.helpdesk.web.InternalApi
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

/** Telemetry sources (admin-managed configuration) and live sessions on them (ADR-0008). */
@RestController
@RequestMapping("${InternalApi.PREFIX}/telemetry")
class TelemetryController(private val telemetry: TelemetryService) {

    @GetMapping("/sources")
    fun list(): List<TelemetrySourceDto> = telemetry.list()

    @GetMapping("/sources/{id}")
    fun get(@PathVariable id: Long): TelemetrySourceDto = telemetry.get(id)

    @Operation(summary = "Create a source", description = "OTLP sources answer with their viewer token, once.")
    @PostMapping("/sources")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    fun create(@Valid @RequestBody req: TelemetrySourceSaveRequest): TelemetrySourceSaved = telemetry.create(req)

    @PutMapping("/sources/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    fun update(@PathVariable id: Long, @Valid @RequestBody req: TelemetrySourceSaveRequest): TelemetrySourceSaved =
        telemetry.update(id, req)

    @Operation(summary = "Issue a new viewer token for an OTLP source (shown once; the old one stops working)")
    @PostMapping("/sources/{id}/view-token")
    @PreAuthorize("hasRole('ADMIN')")
    fun renewViewToken(@PathVariable id: Long): TelemetrySourceSaved = telemetry.renewViewToken(id)

    @Operation(
        summary = "Switch background monitoring of a source (ADR-0010)",
        description = "The backend watches the application itself and keeps its recent logs in memory for agents. " +
            "Pulled sources may need a credential: stored encrypted, never returned; omit it to keep the stored one.",
    )
    @PutMapping("/sources/{id}/monitoring")
    @PreAuthorize("hasRole('ADMIN')")
    fun setMonitoring(@PathVariable id: Long, @Valid @RequestBody req: MonitoringRequest): TelemetrySourceDto =
        telemetry.setMonitoring(id, req)

    @GetMapping("/sources/{id}/monitor")
    fun monitorStatus(@PathVariable id: Long): MonitorStatusDto = telemetry.monitorStatus(id)

    @PutMapping("/sources/{id}/dashboard")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun saveDashboard(@PathVariable id: Long, @Valid @RequestBody req: DashboardSaveRequest) =
        telemetry.saveDashboard(id, req.dashboard)

    @DeleteMapping("/sources/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    fun delete(@PathVariable id: Long) = telemetry.delete(id)

    @Operation(
        summary = "Open a live session",
        description = "The token (from the browser vault) is kept in memory until the session's event stream ends. " +
            "Attach to the stream within a minute.",
    )
    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    fun open(@Valid @RequestBody req: LiveSessionRequest, auth: Authentication): LiveSessionDto =
        LiveSessionDto(telemetry.openSession(auth.name, req.sourceId!!, req.token))

    @ExceptionHandler(ViewTokenException::class)
    fun forbidden(e: ViewTokenException): ProblemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.message!!)

    @ExceptionHandler(TooManySessionsException::class)
    fun tooMany(e: TooManySessionsException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.message!!)
}

/**
 * Event stream of a live session: `metrics`, `logs`, `health`, `scrape-error` and `recovered` events. Ending the
 * stream ends the session; EventSource reconnects get 404 and must open a new session.
 */
@RestController
@RequestMapping("${InternalApi.PREFIX}/telemetry")
class TelemetryEventsController(private val live: LiveSessions) {

    @GetMapping("/sessions/{id}/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun events(@PathVariable id: String, auth: Authentication): SseEmitter =
        live.attach(id, auth.name) ?: throw NoSuchElementException("Session not found")
}
