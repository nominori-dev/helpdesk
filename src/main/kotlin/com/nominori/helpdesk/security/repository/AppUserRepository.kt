package com.nominori.helpdesk.security.repository

import com.nominori.helpdesk.security.model.AppUser
import com.nominori.helpdesk.security.model.Role
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query

interface AppUserRepository : JpaRepository<AppUser, Long> {
    fun findByUsernameIgnoreCase(username: String): AppUser?
    /** Locks the row, so that read-modify-write changes of one user (e.g. their settings) run one after another. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where lower(u.username) = lower(:username)")
    fun findForUpdate(username: String): AppUser?

    fun existsByUsernameIgnoreCase(username: String): Boolean
    fun countByRoleAndEnabledTrue(role: Role): Long
}
