package com.nominori.helpdesk.telemetry.controller

import com.nominori.helpdesk.project.dto.ProjectPrincipal
import com.nominori.helpdesk.telemetry.live.OtlpLogs
import com.nominori.helpdesk.telemetry.service.TelemetryService
import io.swagger.v3.oas.annotations.Hidden
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.json.JsonMapper
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

/**
 * OTLP/HTTP log export (ADR-0008), authenticated with the project's API key (`X-Api-Key`). Records go to live
 * viewers of the project's OTLP sources and are dropped when nobody watches: nothing is stored.
 */
@Hidden
@RestController
class OtlpController(private val telemetry: TelemetryService, private val json: JsonMapper) {

    @PostMapping("/api/v1/otlp/v1/logs")
    fun logs(
        @AuthenticationPrincipal principal: ProjectPrincipal,
        @RequestBody(required = false) body: ByteArray?,
        request: HttpServletRequest,
    ): ResponseEntity<ByteArray> {
        val raw = body ?: ByteArray(0)
        val bytes = if (request.getHeader("Content-Encoding").equals("gzip", ignoreCase = true)) gunzip(raw) else raw
        val protobuf = request.contentType.orEmpty().startsWith("application/x-protobuf")
        val lines = try {
            if (protobuf) OtlpLogs.fromProtobuf(bytes) else OtlpLogs.fromJson(json, bytes)
        } catch (e: Exception) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build()
        }
        telemetry.ingest(principal.project.id, lines)
        // ExportLogsServiceResponse with no partial_success: empty protobuf message, or {} in JSON.
        return if (protobuf) ResponseEntity.ok().header("Content-Type", "application/x-protobuf").body(ByteArray(0))
        else ResponseEntity.ok().header("Content-Type", "application/json").body("{}".toByteArray())
    }

    private fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readNBytes(MAX_INFLATED) }

    private companion object {
        const val MAX_INFLATED = 8 * 1024 * 1024
    }
}
