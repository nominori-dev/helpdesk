package com.nominori.helpdesk.performance.controller.internal

import com.nominori.helpdesk.performance.dto.MeasuringRequest
import com.nominori.helpdesk.performance.dto.PerformanceData
import com.nominori.helpdesk.performance.dto.PerformanceReportDto
import com.nominori.helpdesk.performance.dto.PerformanceReportInfo
import com.nominori.helpdesk.performance.dto.PerformanceReportRequest
import com.nominori.helpdesk.performance.dto.PerformanceSourceDto
import com.nominori.helpdesk.performance.dto.PerformanceStatusDto
import com.nominori.helpdesk.performance.prometheus.PrometheusException
import com.nominori.helpdesk.performance.service.PerformanceService
import com.nominori.helpdesk.web.InternalApi
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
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
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * Performance measurements and reports (ADR-0014). Admins only, reading included: the figures are obtained with the
 * stored application token, which other users do not have.
 */
@RestController
@RequestMapping("${InternalApi.PREFIX}/performance")
@PreAuthorize("hasRole('ADMIN')")
class PerformanceController(private val performance: PerformanceService) {

    @GetMapping("/status")
    fun status(): PerformanceStatusDto = performance.status()

    @GetMapping("/sources")
    fun sources(): List<PerformanceSourceDto> = performance.sources()

    @Operation(
        summary = "Switch measuring of a source",
        description = "Helpdesk reads the application itself, with the credential stored for the source if there is one.",
    )
    @PutMapping("/sources/{id}")
    fun setMeasuring(@PathVariable id: Long, @Valid @RequestBody req: MeasuringRequest, auth: Authentication): PerformanceSourceDto =
        performance.setMeasuring(id, req.enabled!!, auth.name)

    @Operation(summary = "Figures of a period (epoch milliseconds, at most 7 days), not saved")
    @GetMapping("/sources/{id}/measurements")
    fun measurements(@PathVariable id: Long, @RequestParam from: Long, @RequestParam to: Long): PerformanceData =
        performance.measure(id, from, to)

    @GetMapping("/reports")
    fun reports(): List<PerformanceReportInfo> = performance.reports()

    @Operation(summary = "Save the figures of a period as a report")
    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.CREATED)
    fun createReport(@Valid @RequestBody req: PerformanceReportRequest, auth: Authentication): PerformanceReportDto =
        performance.createReport(req, auth.name)

    @GetMapping("/reports/{id}")
    fun report(@PathVariable id: Long): PerformanceReportDto = performance.report(id)

    @DeleteMapping("/reports/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteReport(@PathVariable id: Long) = performance.deleteReport(id)

    @ExceptionHandler(PrometheusException::class)
    fun unavailable(e: PrometheusException): ProblemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.message!!)
}
