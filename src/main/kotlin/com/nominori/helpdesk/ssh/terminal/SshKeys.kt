package com.nominori.helpdesk.ssh.terminal

import org.apache.sshd.common.config.keys.KeyUtils
import org.apache.sshd.common.config.keys.PublicKeyEntry
import org.apache.sshd.common.util.buffer.ByteArrayBuffer
import java.math.BigInteger
import java.security.PublicKey

/** Browser-held key types (ADR-0009): what WebCrypto can sign with and MINA can verify without extra providers. */
object SshKeys {
    const val ECDSA_P256 = "ecdsa-sha2-nistp256"
    val SUPPORTED = setOf(ECDSA_P256)

    /** Parses an OpenSSH public key line (`type base64 [comment]`) of a supported type. */
    fun parsePublicKey(line: String): PublicKey {
        val key = runCatching { PublicKeyEntry.parsePublicKeyEntry(line.trim()).resolvePublicKey(null, emptyMap(), null) }
            .getOrNull() ?: throw IllegalArgumentException("Not an OpenSSH public key")
        val type = KeyUtils.getKeyType(key)
        require(type in SUPPORTED) { "Unsupported key type $type (supported: ${SUPPORTED.joinToString()})" }
        return key
    }

    /**
     * Converts a WebCrypto signature into the SSH signature blob MINA expects from an agent. ECDSA: WebCrypto
     * returns `r || s` (IEEE P1363); SSH wants `mpint r, mpint s`.
     */
    fun sshSignature(algo: String, raw: ByteArray): ByteArray = when (algo) {
        ECDSA_P256 -> {
            require(raw.size == 64) { "ECDSA P-256 signature must be 64 bytes" }
            val buf = ByteArrayBuffer(80, false)
            buf.putMPInt(BigInteger(1, raw.copyOfRange(0, 32)))
            buf.putMPInt(BigInteger(1, raw.copyOfRange(32, 64)))
            buf.compactData
        }
        else -> throw IllegalArgumentException("Unsupported signature algorithm $algo")
    }
}
