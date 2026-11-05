package com.nominori.helpdesk.security.filter

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AttemptLimiterTest {
    private var now = 0L
    private val limiter = AttemptLimiter(maxFailures = 3, windowMillis = 1_000, clock = { now })

    @Test
    fun `blocks after max failures within the window`() {
        repeat(2) { limiter.recordFailure("k") }
        assertFalse(limiter.isBlocked("k"))
        limiter.recordFailure("k")
        assertTrue(limiter.isBlocked("k"))
    }

    @Test
    fun `block lifts once failures age out of the window`() {
        repeat(3) { limiter.recordFailure("k") }
        now += 1_001
        assertFalse(limiter.isBlocked("k"))
    }

    @Test
    fun `keys are independent and reset clears one`() {
        repeat(3) { limiter.recordFailure("a") }
        assertFalse(limiter.isBlocked("b"))
        limiter.reset("a")
        assertFalse(limiter.isBlocked("a"))
    }
}
