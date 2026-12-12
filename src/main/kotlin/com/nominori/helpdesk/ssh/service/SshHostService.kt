package com.nominori.helpdesk.ssh.service

import com.nominori.helpdesk.ssh.dto.SshHostDto
import com.nominori.helpdesk.ssh.dto.SshHostSaveRequest
import com.nominori.helpdesk.ssh.dto.SshSessionLogDto
import com.nominori.helpdesk.ssh.dto.toDto
import com.nominori.helpdesk.ssh.model.SshHost
import com.nominori.helpdesk.ssh.model.SshSessionLog
import com.nominori.helpdesk.ssh.repository.SshHostRepository
import com.nominori.helpdesk.ssh.repository.SshSessionLogRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/** SSH hosts (admin configuration), their trusted host keys and the session log (ADR-0009). */
@Service
class SshHostService(private val hosts: SshHostRepository, private val log: SshSessionLogRepository) {

    @Transactional(readOnly = true)
    fun list(): List<SshHostDto> = hosts.findAllByOrderByNameAsc().map { it.toDto() }

    @Transactional(readOnly = true)
    fun get(id: Long): SshHostDto = find(id).toDto()

    @Transactional
    fun create(req: SshHostSaveRequest): SshHostDto =
        hosts.save(SshHost(req.name!!.trim(), req.host!!.trim(), req.port!!, req.defaultUser!!.trim())).toDto()

    /** Changing the address or port forgets the trusted host key: it belongs to the old server. */
    @Transactional
    fun update(id: Long, req: SshHostSaveRequest): SshHostDto {
        val h = find(id)
        val host = req.host!!.trim()
        if (h.host != host || h.port != req.port) h.hostKeyFingerprint = null
        h.name = req.name!!.trim(); h.host = host; h.port = req.port!!; h.defaultUser = req.defaultUser!!.trim()
        return h.toDto()
    }

    @Transactional
    fun delete(id: Long) = hosts.delete(find(id))

    /** Trust the host key seen on the next connection again (after a planned server key change). */
    @Transactional
    fun forgetHostKey(id: Long) {
        find(id).hostKeyFingerprint = null
    }

    @Transactional
    fun trustHostKey(id: Long, fingerprint: String) {
        val h = find(id)
        check(h.hostKeyFingerprint == null || h.hostKeyFingerprint == fingerprint) { "Host key already trusted" }
        h.hostKeyFingerprint = fingerprint
    }

    @Transactional
    fun logStart(username: String, host: SshHostDto, remoteUser: String, clientIp: String?): Long =
        log.save(SshSessionLog(username, host.id, host.name, remoteUser, clientIp, Instant.now())).id!!

    @Transactional
    fun logEnd(id: Long, outcome: String) {
        log.findById(id).ifPresent { it.endedAt = Instant.now(); it.outcome = outcome.take(200) }
    }

    @Transactional(readOnly = true)
    fun sessions(limit: Int): List<SshSessionLogDto> =
        log.findAllByOrderByStartedAtDesc(PageRequest.of(0, limit.coerceIn(1, 500))).map { it.toDto() }

    private fun find(id: Long) = hosts.findById(id).orElseThrow { NoSuchElementException("SSH host $id not found") }
}
