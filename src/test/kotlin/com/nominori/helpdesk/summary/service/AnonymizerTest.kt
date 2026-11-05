package com.nominori.helpdesk.summary.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnonymizerTest {
    private val anon = RegexAnonymizer()

    @Test
    fun `scrubs sensitive values`() {
        val cases = mapOf(
            "contact john.doe@example.com now" to "contact [EMAIL] now",
            "connect to 192.168.1.20 failed" to "connect to [IP] failed",
            "at /Users/john/dev/app/Main.kt:12" to "at /Users/[USER]/dev/app/Main.kt:12",
            "at /home/alice/.cache/x" to "at /home/[USER]/.cache/x",
            "C:\\Users\\Bob\\AppData\\app.exe" to "C:\\Users\\[USER]\\AppData\\app.exe",
            "Authorization: Bearer abc.def-123" to "Authorization: Bearer [TOKEN]",
            "password=hunter2&x=1" to "password=[REDACTED]&x=1",
            "api_key: \"s3cr3t\"" to "api_key: \"[REDACTED]\"",
            "token ghp_abcdefghijklmnopqrstuvwxyz0123" to "token [TOKEN]",
            "peer fe80::1ff:fe23:4567:890a" to "peer [IP]",
        )
        cases.forEach { (input, expected) -> assertEquals(expected, anon.apply(input), "input: $input") }
    }

    @Test
    fun `leaves harmless text alone`() {
        val text = "NullPointerException at com.acme.Service.run(Service.kt:42) at 12:30:45, std::vector, token expired"
        assertEquals(text, anon.apply(text))
    }

    @Test
    fun `scrubs jwt and long hex`() {
        val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTYifQ.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV"
        assertFalse(anon.apply("t=$jwt").contains("eyJ"))
        assertTrue(anon.apply("id 0123456789abcdef0123456789abcdef").contains("[TOKEN]"))
    }

    @Test
    fun `null and empty are safe`() {
        assertEquals("", anon.apply(null))
        assertEquals("", anon.apply(""))
    }
}
