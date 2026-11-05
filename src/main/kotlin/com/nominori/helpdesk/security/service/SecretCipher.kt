package com.nominori.helpdesk.security.service

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM encryption for secrets stored in connection configs. The key is derived from `helpdesk.secret-key`. */
@Component
class SecretCipher(@Value("\${helpdesk.secret-key:}") passphrase: String) {
    private val key: SecretKeySpec
    private val random = SecureRandom()

    init {
        require(passphrase.length >= 16) {
            "helpdesk.secret-key (env HELPDESK_SECRET_KEY) must be set to a random value of at least 16 characters"
        }
        key = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(passphrase.toByteArray()), "AES")
    }

    fun encrypt(plain: String): String {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return PREFIX + Base64.getEncoder().encodeToString(iv + cipher.doFinal(plain.toByteArray()))
    }

    fun decrypt(stored: String): String {
        if (!stored.startsWith(PREFIX)) return stored
        val raw = Base64.getDecoder().decode(stored.removePrefix(PREFIX))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw.copyOfRange(0, 12))) }
        return String(cipher.doFinal(raw, 12, raw.size - 12))
    }

    companion object {
        const val PREFIX = "enc:"
    }
}
