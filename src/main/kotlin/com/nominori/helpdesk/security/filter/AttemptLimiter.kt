package com.nominori.helpdesk.security.filter

import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory sliding-window failure counter. A key is blocked once it has [maxFailures] failures within
 * [windowMillis]; the block lifts by itself as old failures age out. State is per instance (not shared
 * across nodes) and lost on restart, which is fine for brute-force damping on a single-node deployment.
 */
class AttemptLimiter(
    private val maxFailures: Int,
    private val windowMillis: Long,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val failures = ConcurrentHashMap<String, ArrayDeque<Long>>()

    fun isBlocked(key: String): Boolean {
        val q = failures[key] ?: return false
        synchronized(q) { prune(q); return q.size >= maxFailures }
    }

    fun recordFailure(key: String) {
        val q = failures.computeIfAbsent(key) { ArrayDeque() }
        synchronized(q) { prune(q); q.addLast(clock()) }
        if (failures.size > MAX_KEYS) failures.entries.removeIf { (_, v) -> synchronized(v) { prune(v); v.isEmpty() } }
    }

    fun reset(key: String) {
        failures.remove(key)
    }

    private fun prune(q: ArrayDeque<Long>) {
        val cutoff = clock() - windowMillis
        while (q.isNotEmpty() && q.first() <= cutoff) q.removeFirst()
    }

    private companion object {
        const val MAX_KEYS = 10_000
    }
}
