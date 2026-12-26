package com.nominori.helpdesk.connection.controller.internal

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.ConnectionDto
import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.dto.ConnectionTypeDto
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.web.InternalApi
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** New connection. Field values are keyed by [com.nominori.helpdesk.connection.dto.FieldSpec.name]. */
data class ConnectionCreateRequest(
    @field:NotBlank @field:Size(max = 150) val name: String?,
    @field:NotNull val type: ConnectionType?,
    @field:Size(max = 255) val description: String? = null,
    val values: Map<String, String>? = null,
    /** Required when [type] is PLUGIN. */
    @field:Size(max = 100) val pluginType: String? = null,
)

/** Changes a connection; its type is fixed. A blank secret value keeps the stored secret. */
data class ConnectionUpdateRequest(
    @field:NotBlank @field:Size(max = 150) val name: String?,
    @field:Size(max = 255) val description: String? = null,
    val values: Map<String, String>? = null,
)

/** Tests (possibly unsaved) values; with [id], blank secrets reuse that connection's stored ones. */
data class ConnectionTestRequest(
    val id: Long? = null,
    @field:NotNull val type: ConnectionType?,
    val values: Map<String, String>? = null,
    @field:Size(max = 100) val pluginType: String? = null,
)

/**
 * Connections (credentials of external systems), admin-only.
 * Secrets are write-only: responses carry secret fields as empty strings, never their values.
 */
@RestController
@RequestMapping(InternalApi.PREFIX)
@PreAuthorize("hasRole('ADMIN')")
class ConnectionController(private val connections: ConnectionService) {

    /** Supported types and their field specs, so the frontend can render the configuration form. */
    @GetMapping("/connection-types")
    fun types(): List<ConnectionTypeDto> = connections.types()

    @GetMapping("/connections")
    fun list(
        @RequestParam(required = false) type: ConnectionType?,
        @RequestParam(required = false) pluginType: String?,
    ): List<ConnectionDto> = connections.list(type, pluginType)

    @GetMapping("/connections/{id}")
    fun get(@PathVariable id: Long): ConnectionDto = find(id)

    @PostMapping("/connections")
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody req: ConnectionCreateRequest): ConnectionDto =
        connections.save(ConnectionSaveRequest(null, req.name!!, req.type!!, req.description, req.values.orEmpty(), req.pluginType))

    @PutMapping("/connections/{id}")
    fun update(@PathVariable id: Long, @Valid @RequestBody req: ConnectionUpdateRequest): ConnectionDto =
        connections.save(ConnectionSaveRequest(id, req.name!!, find(id).type, req.description, req.values.orEmpty()))

    /** Fails with 400 while a pipeline step still uses the connection. */
    @DeleteMapping("/connections/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: Long) {
        connections.delete(id)
    }

    /** Runs the type's credential check; the outcome is in the body (`success` false on failure), not the status. */
    @PostMapping("/connections/test")
    fun test(@Valid @RequestBody req: ConnectionTestRequest): ActionResult {
        req.id?.let(::find)
        return connections.test(req.id, req.type!!, req.values.orEmpty(), req.pluginType)
    }

    private fun find(id: Long): ConnectionDto = connections.get(id) ?: throw NoSuchElementException("Connection not found")
}
