package com.nominori.helpdesk.connection.repository

import com.nominori.helpdesk.connection.model.Connection
import com.nominori.helpdesk.connection.model.ConnectionType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface ConnectionRepository : JpaRepository<Connection, Long> {
    fun findByNameIgnoreCase(name: String): Connection?
    fun findByTypeOrderByNameAsc(type: ConnectionType): List<Connection>

    @Query("select distinct c.pluginType from Connection c where c.pluginType is not null")
    fun pluginTypes(): Set<String>
}
