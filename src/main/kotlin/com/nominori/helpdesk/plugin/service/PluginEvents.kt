package com.nominori.helpdesk.plugin.service

import com.nominori.helpdesk.plugin.client.PluginCallException
import com.nominori.helpdesk.plugin.dto.PluginEventType
import com.nominori.helpdesk.report.dto.WorkflowStatus
import com.nominori.helpdesk.report.event.ReportCreatedEvent
import com.nominori.helpdesk.report.event.ReportWorkflowChangedEvent
import com.nominori.helpdesk.report.service.ReportService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.Async
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.event.TransactionalEventListener
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** An event as plugins receive it. It carries ids only; a plugin reads the report through the plugin API. */
data class PluginEvent(
    /** The same for every attempt to deliver the event. */
    val id: String,
    val type: PluginEventType,
    val occurredAt: Instant,
    val reportId: Long,
    val projectId: Long,
    val from: WorkflowStatus? = null,
    val to: WorkflowStatus? = null,
)

/**
 * Sends report events to the plugins that subscribe to them. Like pipeline runs the events are stored with the change
 * that caused them, so a restart does not lose them; a plugin that keeps failing misses the event.
 */
@Component
class PluginEvents(private val registry: PluginRegistry, private val reports: ReportService) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Async(PluginEventConfig.NAME)
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @TransactionalEventListener
    fun onCreated(event: ReportCreatedEvent) = publish(PluginEventType.REPORT_CREATED, event.reportId)

    @Async(PluginEventConfig.NAME)
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @TransactionalEventListener
    fun onStatusChanged(event: ReportWorkflowChangedEvent) =
        publish(PluginEventType.REPORT_STATUS_CHANGED, event.reportId, event.from, event.to)

    private fun publish(type: PluginEventType, reportId: Long, from: WorkflowStatus? = null, to: WorkflowStatus? = null) {
        val subscribers = registry.enabled().filter { type in it.manifest.events }
        if (subscribers.isEmpty()) return
        val projectId = reports.detail(reportId)?.project?.id ?: return
        val event = PluginEvent(UUID.randomUUID().toString(), type, Instant.now(), reportId, projectId, from, to)
        subscribers.filter { it.allows(projectId) }.forEach { deliver(it, event) }
    }

    private fun deliver(plugin: InstalledPlugin, event: PluginEvent) {
        for (delay in RETRY_DELAYS + null) {
            try {
                return registry.call(plugin, "/events", event, TIMEOUT) { }
            } catch (e: PluginCallException) {
                if (delay == null || !e.retryable) {
                    log.warn("Plugin {} did not take event {} of report {}", plugin.key, event.type.value, event.reportId)
                    return
                }
                Thread.sleep(delay.toMillis())
            }
        }
    }

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(10)
        val RETRY_DELAYS = listOf(Duration.ofSeconds(1), Duration.ofSeconds(5))
    }
}

/** Separate from the pipeline's threads, so that a slow plugin does not hold up pipelines. */
@Configuration
class PluginEventConfig {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Not a default candidate, so Spring Boot keeps its own `applicationTaskExecutor`. */
    @Bean(name = [NAME], defaultCandidate = false)
    fun pluginEventExecutor() = ThreadPoolTaskExecutor().apply {
        corePoolSize = 2
        maxPoolSize = 2
        queueCapacity = 1000
        setThreadNamePrefix("plugin-event-")
        setRejectedExecutionHandler { _, _ -> log.warn("Too many plugin events; this one stays pending and is sent after a restart") }
    }

    companion object {
        const val NAME = "pluginEventExecutor"
    }
}
