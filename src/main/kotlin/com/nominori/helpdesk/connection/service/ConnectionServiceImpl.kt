package com.nominori.helpdesk.connection.service

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.ConnectionDto
import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.dto.ConnectionTypeDto
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.event.ConnectionDeletingEvent
import com.nominori.helpdesk.connection.model.Connection
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.provider.ConnectionProvider
import com.nominori.helpdesk.connection.repository.ConnectionRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ConnectionServiceImpl(
    private val connections: ConnectionRepository,
    private val codec: ConfigCodec,
    providers: List<ConnectionProvider>,
    private val publisher: ApplicationEventPublisher,
) : ConnectionService {
    private val providerByType = providers.associateBy { it.type }

    private fun provider(type: ConnectionType) = providerByType.getValue(type)

    override fun fields(type: ConnectionType): List<FieldSpec> = provider(type).fields

    override fun types(): List<ConnectionTypeDto> =
        ConnectionType.entries.filter { it in providerByType }.map { ConnectionTypeDto(it, it.label, provider(it).fields) }

    @Transactional(readOnly = true)
    override fun list(type: ConnectionType?): List<ConnectionDto> =
        (if (type == null) connections.findAll().sortedBy { it.name.lowercase() }
        else connections.findByTypeOrderByNameAsc(type)).map { toDto(it) }

    @Transactional(readOnly = true)
    override fun get(id: Long): ConnectionDto? = connections.findById(id).orElse(null)?.let { toDto(it) }

    @Transactional
    override fun save(req: ConnectionSaveRequest): ConnectionDto {
        val name = req.name.trim()
        require(name.isNotEmpty()) { "Name is required" }
        require(name.length <= 150) { "Name is too long (max 150)" }
        val sameName = connections.findByNameIgnoreCase(name)
        require(sameName == null || sameName.id == req.id) { "A connection with this name already exists" }

        val existing = req.id?.let { connections.findById(it).orElseThrow() }
        val type = existing?.type ?: req.type
        val config = codec.encode(provider(type).fields, req.values, existing?.config)
        val description = req.description?.trim()?.ifEmpty { null }
        val saved = if (existing != null) {
            existing.name = name
            existing.description = description
            existing.config = config
            existing
        } else {
            connections.save(Connection(name, type, description, config))
        }
        return toDto(saved)
    }

    @Transactional
    override fun delete(id: Long) {
        val c = connections.findById(id).orElseThrow()
        publisher.publishEvent(ConnectionDeletingEvent(id))
        connections.delete(c)
    }

    @Transactional(readOnly = true)
    override fun test(id: Long?, type: ConnectionType, values: Map<String, String>): ActionResult {
        val existing = id?.let { connections.findById(it).orElse(null) }
        val p = provider(type)
        val stored = runCatching { codec.encode(p.fields, values, existing?.takeIf { it.type == type }?.config) }
            .getOrElse { return ActionResult(false, it.message ?: "Invalid configuration") }
        return runCatching { p.test(codec.decode(stored)) }
            .getOrElse { ActionResult(false, "${it.javaClass.simpleName}: ${it.message}") }
    }

    @Transactional(readOnly = true)
    override fun resolve(id: Long): Map<String, String> =
        codec.decode(connections.findById(id).orElseThrow { IllegalStateException("Connection no longer exists") }.config)

    @Transactional(readOnly = true)
    override fun typeOf(id: Long): ConnectionType? = connections.findById(id).orElse(null)?.type

    @Transactional
    override fun setSecret(id: Long, field: String, value: String?) {
        val c = connections.findById(id).orElseThrow()
        require(provider(c.type).fields.any { it.name == field && it.secret }) { "$field is not a secret field" }
        c.config = codec.withSecret(c.config, field, value)
    }

    private fun toDto(c: Connection): ConnectionDto {
        val p = provider(c.type)
        return ConnectionDto(
            c.id!!, c.name, c.type, c.description,
            summary = p.summary(codec.decode(c.config)),
            values = codec.masked(p.fields, c.config),
        )
    }
}
