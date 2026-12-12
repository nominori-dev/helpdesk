package com.nominori.helpdesk.telemetry.repository

import com.nominori.helpdesk.telemetry.model.TelemetrySource
import org.springframework.data.jpa.repository.JpaRepository

interface TelemetrySourceRepository : JpaRepository<TelemetrySource, Long> {
    fun findAllByOrderByNameAsc(): List<TelemetrySource>
}
