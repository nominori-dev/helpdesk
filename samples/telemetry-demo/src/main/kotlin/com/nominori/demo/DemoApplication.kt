package com.nominori.demo

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

/**
 * Telemetry demo for helpdesk: a tiny shop API with Spring Boot Actuator (Prometheus metrics, log file, health)
 * behind a bearer token, a traffic generator so the charts move, and optional OTLP/HTTP log export.
 */
@SpringBootApplication
@EnableScheduling
class DemoApplication

fun main(args: Array<String>) {
    runApplication<DemoApplication>(*args)
}
