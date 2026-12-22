package com.nominori.helpdesk.mcp.repository

import com.nominori.helpdesk.mcp.model.AccessToken
import com.nominori.helpdesk.mcp.model.OAuthClient
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant

interface OAuthClientRepository : JpaRepository<OAuthClient, Long> {
    fun findByClientId(clientId: String): OAuthClient?

    /**
     * Clients without a grant: abandoned registrations that never got one, created before [registeredBefore], and
     * clients last used before [usedBefore].
     */
    @Modifying
    @Query(
        "delete from OAuthClient c where ((c.lastUsedAt is null and c.createdAt < :registeredBefore) or c.lastUsedAt < :usedBefore) " +
            "and not exists (select 1 from AccessToken t where t.clientId = c.id)",
    )
    fun deleteUnused(registeredBefore: Instant, usedBefore: Instant): Int
}

interface AccessTokenRepository : JpaRepository<AccessToken, Long> {
    fun findByTokenHash(hash: String): AccessToken?
    fun findByRefreshHash(hash: String): AccessToken?
    fun findByPreviousRefreshHash(hash: String): AccessToken?
    fun findAllByUserIdOrderByCreatedAtDesc(userId: Long): List<AccessToken>
    fun countByUserId(userId: Long): Long

    /** Writes only this column, so it cannot undo a token rotation that runs at the same time. */
    @Modifying
    @Query("update AccessToken t set t.lastUsedAt = :now where t.id = :id")
    fun touch(id: Long, now: Instant): Int

    @Modifying
    @Query("delete from AccessToken t where t.userId = :userId")
    fun deleteByUser(userId: Long): Int

    /** Personal tokens past their expiry and OAuth grants whose refresh token expired. */
    @Modifying
    @Query(
        "delete from AccessToken t where (t.refreshExpiresAt is null and t.expiresAt < :now) " +
            "or (t.refreshExpiresAt is not null and t.refreshExpiresAt < :now)",
    )
    fun deleteExpired(now: Instant): Int
}
