package com.nominori.helpdesk.connection.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.ConnectionDto
import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.dto.ConnectionTypeDto
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.model.ConnectionType

interface ConnectionService {
    fun fields(type: ConnectionType): List<FieldSpec>

    /** All supported connection types with their field specs. */
    fun types(): List<ConnectionTypeDto>
    fun list(type: ConnectionType? = null): List<ConnectionDto>
    fun get(id: Long): ConnectionDto?
    fun save(req: ConnectionSaveRequest): ConnectionDto

    /** Fails when a pipeline step still uses the connection. */
    fun delete(id: Long)

    /** Checks the (possibly unsaved) values; blank secrets reuse the stored ones of connection [id]. */
    fun test(id: Long?, type: ConnectionType, values: Map<String, String>): ActionResult

    /** Decrypted values for executing a pipeline step. Never hand this to the UI. */
    fun resolve(id: Long): Map<String, String>

    /** Type of connection [id], or null when it does not exist. */
    fun typeOf(id: Long): ConnectionType?

    /**
     * Stores (encrypted) or clears ([value] null) the secret field [field] of connection [id], bypassing the
     * write-only rule of [save] where a blank secret keeps the stored one.
     */
    fun setSecret(id: Long, field: String, value: String?)
}
