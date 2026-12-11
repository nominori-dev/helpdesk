package com.nominori.helpdesk.pipeline.service

import org.slf4j.LoggerFactory
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler
import org.springframework.beans.factory.DisposableBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.AsyncConfigurer
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.Executor

/**
 * Bounded executor for asynchronous event listeners, i.e. pipeline runs (ADR-0003).
 *
 * When the queue is full a run is dropped here, but its event publication stays incomplete in the registry,
 * so it is re-run on the next start (`spring.modulith.events.republish-outstanding-events-on-restart`).
 * Deliberately not a bean, so Spring Boot keeps its own `applicationTaskExecutor` for MVC async requests.
 */
@Configuration
@EnableAsync
@EnableConfigurationProperties(PipelineProperties::class)
class AsyncConfig(props: PipelineProperties) : AsyncConfigurer, DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)

    private val executor = ThreadPoolTaskExecutor().apply {
        corePoolSize = props.executor.poolSize
        maxPoolSize = props.executor.poolSize
        queueCapacity = props.executor.queueCapacity
        setThreadNamePrefix("pipeline-")
        setWaitForTasksToCompleteOnShutdown(true)
        setAwaitTerminationMillis(props.executor.awaitTermination.toMillis())
        setRejectedExecutionHandler { _, _ ->
            log.warn("Pipeline queue is full; the run stays pending in the event registry and is retried on restart")
        }
        initialize()
    }

    override fun getAsyncExecutor(): Executor = executor

    override fun getAsyncUncaughtExceptionHandler() = AsyncUncaughtExceptionHandler { ex, method, _ ->
        log.error("Asynchronous {} failed", method.name, ex)
    }

    override fun destroy() = executor.shutdown()
}
