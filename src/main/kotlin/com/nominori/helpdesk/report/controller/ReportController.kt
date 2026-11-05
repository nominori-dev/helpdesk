package com.nominori.helpdesk.report.controller

import com.nominori.helpdesk.report.dto.ReportAccepted
import com.nominori.helpdesk.report.dto.ReportRequest
import com.nominori.helpdesk.report.service.ReportService
import com.nominori.helpdesk.security.filter.ProjectPrincipal
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/reports")
class ReportController(private val service: ReportService) {

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun submit(
        @AuthenticationPrincipal principal: ProjectPrincipal,
        @Valid @RequestBody req: ReportRequest,
    ): ReportAccepted = service.accept(principal.project, req)
}
