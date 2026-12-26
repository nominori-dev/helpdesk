package com.nominori.helpdesk.plugin.repository

import com.nominori.helpdesk.plugin.model.Plugin
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

interface PluginRepository : JpaRepository<Plugin, Long> {
    fun findByKey(key: String): Plugin?
    fun findByTokenHash(tokenHash: String): Plugin?

    /** In its own transaction: calls to plugins also happen inside read-only ones. */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query("update Plugin p set p.lastError = :error, p.lastErrorAt = :at where p.id = :id")
    fun recordOutcome(id: Long, error: String?, at: Instant?)
}
