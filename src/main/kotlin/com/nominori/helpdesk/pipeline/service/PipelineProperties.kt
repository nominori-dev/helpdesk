package com.nominori.helpdesk.pipeline.service

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration
import kotlin.math.pow

/** `helpdesk.pipeline.*` settings for pipeline execution (ADR-0003). */
@ConfigurationProperties("helpdesk.pipeline")
data class PipelineProperties(
    val executor: Executor = Executor(),
    val retry: Retry = Retry(),
    /** Re-queue reports left NEW/PROCESSING without pending work when the application is ready. */
    val startupSweep: Boolean = true,
    /** Lifetime of one Server-Sent Events stream; clients reconnect afterwards. */
    val sseTimeout: Duration = Duration.ofMinutes(30),
) {
    data class Executor(
        val poolSize: Int = 4,
        val queueCapacity: Int = 500,
        val awaitTermination: Duration = Duration.ofSeconds(30),
    )

    data class Retry(
        /** Attempts per step for transient failures; 1 disables retries. */
        val maxAttempts: Int = 4,
        val initialBackoff: Duration = Duration.ofSeconds(2),
        val multiplier: Double = 2.0,
        val maxBackoff: Duration = Duration.ofMinutes(1),
    ) {
        /** Delay after the [failedAttempt]-th attempt (1-based): initial * multiplier^(n-1), capped at [maxBackoff]. */
        fun backoff(failedAttempt: Int): Duration {
            val millis = initialBackoff.toMillis() * multiplier.pow(failedAttempt - 1)
            return Duration.ofMillis(minOf(millis, maxBackoff.toMillis().toDouble()).toLong())
        }
    }
}
