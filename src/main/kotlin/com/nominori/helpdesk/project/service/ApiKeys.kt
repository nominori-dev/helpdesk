package com.nominori.helpdesk.project.service

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

object ApiKeys {
    private val random = SecureRandom()

    fun generate(): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        return "hd_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** Keys are high-entropy random values, so a fast SHA-256 digest is sufficient (and allows indexed lookup). */
    fun hash(key: String): String =
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
}
