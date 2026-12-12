package com.nominori.helpdesk.telemetry.service

import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceDto
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaveRequest
import com.nominori.helpdesk.telemetry.dto.TelemetrySourceSaved
import com.nominori.helpdesk.telemetry.dto.toDto
import com.nominori.helpdesk.telemetry.live.LiveSessions
import com.nominori.helpdesk.telemetry.live.OtlpLogLine
import com.nominori.helpdesk.telemetry.model.TelemetryKind
import com.nominori.helpdesk.telemetry.model.TelemetrySource
import com.nominori.helpdesk.telemetry.repository.TelemetrySourceRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.HexFormat

/** Viewer token does not match the source's. */
class ViewTokenException : RuntimeException("Wrong viewer token")

/** Telemetry sources (configuration) and live sessions on them (ADR-0008). */
@Service
class TelemetryService(
    private val sources: TelemetrySourceRepository,
    private val projects: ProjectService,
    private val live: LiveSessions,
) {
    private val random = SecureRandom()

    @Transactional(readOnly = true)
    fun list(): List<TelemetrySourceDto> = sources.findAllByOrderByNameAsc().map { it.toDto() }

    @Transactional(readOnly = true)
    fun get(id: Long): TelemetrySourceDto = find(id).toDto()

    @Transactional
    fun create(req: TelemetrySourceSaveRequest): TelemetrySourceSaved {
        val source = TelemetrySource(req.projectId!!, "", req.kind!!)
        apply(source, req)
        val token = if (source.kind == TelemetryKind.OTLP_PUSH) newViewToken(source) else null
        return TelemetrySourceSaved(sources.save(source).toDto(), token)
    }

    @Transactional
    fun update(id: Long, req: TelemetrySourceSaveRequest): TelemetrySourceSaved {
        val source = find(id)
        apply(source, req)
        val token = if (source.kind == TelemetryKind.OTLP_PUSH && source.viewTokenHash == null) newViewToken(source) else null
        if (source.kind != TelemetryKind.OTLP_PUSH) source.viewTokenHash = null
        return TelemetrySourceSaved(source.toDto(), token)
    }

    /** Issues a new viewer token for an OTLP source; the old one stops working. */
    @Transactional
    fun renewViewToken(id: Long): TelemetrySourceSaved {
        val source = find(id)
        require(source.kind == TelemetryKind.OTLP_PUSH) { "Only OTLP sources have a viewer token" }
        return TelemetrySourceSaved(source.toDto(), newViewToken(source))
    }

    @Transactional
    fun saveDashboard(id: Long, dashboard: String?) {
        find(id).dashboard = dashboard?.ifBlank { null }
    }

    @Transactional
    fun delete(id: Long) {
        sources.delete(find(id))
    }

    /** Opens a live session for [user]; for OTLP sources [token] must be the viewer token. */
    @Transactional(readOnly = true)
    fun openSession(user: String, sourceId: Long, token: String?): String {
        val source = find(sourceId)
        if (source.kind == TelemetryKind.OTLP_PUSH) {
            val expected = source.viewTokenHash ?: throw ViewTokenException()
            if (!MessageDigest.isEqual(hash(token.orEmpty().trim()).toByteArray(), expected.toByteArray())) throw ViewTokenException()
        }
        return live.open(user, source, token)
    }

    /** OTLP records pushed by an application of [projectId]; false when nobody watches (they are dropped). */
    fun ingest(projectId: Long, lines: List<OtlpLogLine>): Boolean = live.publishOtlp(projectId, lines)

    private fun apply(source: TelemetrySource, req: TelemetrySourceSaveRequest) {
        val name = req.name!!.trim()
        require(name.isNotEmpty()) { "Name is required" }
        requireNotNull(projects.get(req.projectId!!)) { "Project not found" }
        val kind = req.kind!!
        val url = req.baseUrl?.trim()?.trimEnd('/')?.ifEmpty { null }
        if (kind.pulled) {
            requireNotNull(url) { "URL is required" }
            val uri = runCatching { URI.create(url) }.getOrNull()
            require(uri != null && uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) { "URL must be http(s)" }
        }
        source.projectId = req.projectId
        source.name = name
        source.kind = kind
        source.baseUrl = if (kind.pulled) url else null
        source.serviceName = if (kind == TelemetryKind.OTLP_PUSH) req.serviceName?.trim()?.ifEmpty { null } else null
        source.scrapeIntervalSeconds = req.scrapeIntervalSeconds ?: 5
    }

    private fun newViewToken(source: TelemetrySource): String {
        val token = "hdv_" + HexFormat.of().formatHex(ByteArray(24).also(random::nextBytes))
        source.viewTokenHash = hash(token)
        return token
    }

    private fun hash(token: String) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))

    private fun find(id: Long) = sources.findById(id).orElseThrow { NoSuchElementException("Telemetry source not found") }
}
