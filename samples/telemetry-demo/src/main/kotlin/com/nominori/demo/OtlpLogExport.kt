package com.nominori.demo

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.ThrowableProxyUtil
import ch.qos.logback.core.AppenderBase
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Ships log events to helpdesk as OTLP/HTTP JSON (`POST /api/v1/otlp/v1/logs` with the project's API key), the
 * same thing the OpenTelemetry Java agent's log exporter does. Kept dependency-free on purpose; a real app would
 * use the OpenTelemetry SDK or agent instead.
 */
@Component
class OtlpLogExport(
    @Value("\${demo.otlp.endpoint:}") private val endpoint: String,
    @Value("\${demo.otlp.api-key:}") private val apiKey: String,
    @Value("\${spring.application.name}") private val service: String,
    private val json: JsonMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val queue = ArrayBlockingQueue<ILoggingEvent>(5_000)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()

    @EventListener(ApplicationReadyEvent::class)
    fun start() {
        if (endpoint.isBlank() || apiKey.isBlank()) {
            log.info("OTLP log export off (set DEMO_OTLP_ENDPOINT and DEMO_OTLP_API_KEY to enable)")
            return
        }
        val appender = object : AppenderBase<ILoggingEvent>() {
            override fun append(e: ILoggingEvent) {
                // never export our own export errors, and drop when the queue is full
                if (e.loggerName != OtlpLogExport::class.java.name) { e.prepareForDeferredProcessing(); queue.offer(e) }
            }
        }
        val ctx = LoggerFactory.getILoggerFactory() as LoggerContext
        appender.context = ctx
        appender.name = "otlp"
        appender.start()
        ctx.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(appender)
        scheduler.scheduleWithFixedDelay(::flush, 2, 2, TimeUnit.SECONDS)
        log.info("OTLP log export to {} as service {}", endpoint, service)
    }

    @PreDestroy
    fun stop() {
        scheduler.shutdown()
        flush()
    }

    private fun flush() {
        val batch = ArrayList<ILoggingEvent>()
        queue.drainTo(batch, 500)
        if (batch.isEmpty()) return
        val body = json.writeValueAsBytes(mapOf("resourceLogs" to listOf(mapOf(
            "resource" to mapOf("attributes" to listOf(attr("service.name", service))),
            "scopeLogs" to listOf(mapOf("scope" to mapOf("name" to "telemetry-demo"), "logRecords" to batch.map(::record))),
        ))))
        val req = HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json").header("X-Api-Key", apiKey)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build()
        runCatching { http.send(req, HttpResponse.BodyHandlers.discarding()) }
            .onSuccess { if (it.statusCode() >= 300) log.warn("OTLP export answered {}", it.statusCode()) }
            .onFailure { log.warn("OTLP export failed: {}", it.toString()) }
    }

    private fun record(e: ILoggingEvent): Map<String, Any> {
        val text = e.formattedMessage + (e.throwableProxy?.let { "\n" + ThrowableProxyUtil.asString(it) } ?: "")
        return mapOf(
            "timeUnixNano" to (e.timeStamp * 1_000_000).toString(),
            "severityText" to e.level.toString(),
            "severityNumber" to when (e.level.toInt()) { 40000 -> 17; 30000 -> 13; 20000 -> 9; 10000 -> 5; else -> 1 },
            "body" to mapOf("stringValue" to text),
            "attributes" to listOf(attr("logger", e.loggerName), attr("thread", e.threadName)),
        )
    }

    private fun attr(key: String, value: String) = mapOf("key" to key, "value" to mapOf("stringValue" to value))
}
