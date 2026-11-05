package com.nominori.helpdesk.security.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecretCipherTest {
    @Test
    fun `secret cipher round trips and rejects short keys`() {
        val c = SecretCipher("0123456789abcdef-test")
        val enc = c.encrypt("ghp_secret")
        assertTrue(enc.startsWith("enc:"))
        assertFalse(enc.contains("ghp_secret"))
        assertEquals("ghp_secret", c.decrypt(enc))
        assertEquals("plain", c.decrypt("plain"))
        assertFailsWith<IllegalArgumentException> { SecretCipher("short") }
    }
}
