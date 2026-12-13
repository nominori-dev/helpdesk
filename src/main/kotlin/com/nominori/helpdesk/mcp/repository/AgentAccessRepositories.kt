package com.nominori.helpdesk.mcp.repository

import com.nominori.helpdesk.mcp.model.AccessToken
import com.nominori.helpdesk.mcp.model.OAuthClient
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant

interface OAuthClientRepository : JpaRepository<OAuthClient, Long> {
    fun findByClientId(clientId: String): OAuthClient?

    /** Registrations that never got a grant, older than [before] (abandoned sign-ins). */
    @Modifying
    @Query("delete from OAuthClient c where c.createdAt < :before and not exists (select 1 from AccessToken t where t.clientId = c.id)")
    fun deleteUnused(before: Instant): Int
}

interface AccessTokenRepository : JpaRepository<AccessToken, Long> {
    fun findByTokenHash(hash: String): AccessToken?
    fun findByRefreshHash(hash: String): AccessToken?
    fun findByPreviousRefreshHash(hash: String): AccessToken?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<AccessToken>
    fun countByUserId(userId: Long): Long

    /** Personal tokens past their expiry and OAuth grants whose refresh token expired. */
    @Modifying
    @Query(
        "delete from AccessToken t where (t.refreshExpiresAt is null and t.expiresAt < :now) " +
            "or (t.refreshExpiresAt is not null and t.refreshExpiresAt < :now)",
    )
    fun deleteExpired(now: Instant): Int
}
