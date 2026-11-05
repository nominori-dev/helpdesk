package com.nominori.helpdesk.connection.repository

import com.nominori.helpdesk.connection.model.Connection
import com.nominori.helpdesk.connection.model.ConnectionType
import org.springframework.data.jpa.repository.JpaRepository

interface ConnectionRepository : JpaRepository<Connection, Long> {
    fun findByNameIgnoreCase(name: String): Connection?
    fun findByTypeOrderByNameAsc(type: ConnectionType): List<Connection>
}
