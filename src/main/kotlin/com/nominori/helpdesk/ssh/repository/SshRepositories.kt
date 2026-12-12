package com.nominori.helpdesk.ssh.repository

import com.nominori.helpdesk.ssh.model.SshHost
import com.nominori.helpdesk.ssh.model.SshSessionLog
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository

interface SshHostRepository : JpaRepository<SshHost, Long> {
    fun findAllByOrderByNameAsc(): List<SshHost>
}

interface SshSessionLogRepository : JpaRepository<SshSessionLog, Long> {
    fun findAllByOrderByStartedAtDesc(page: Pageable): List<SshSessionLog>
}
