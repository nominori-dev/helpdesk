package com.nominori.helpdesk.ssh.terminal

import org.apache.sshd.client.keyverifier.ServerKeyVerifier
import org.apache.sshd.client.session.ClientSession
import org.apache.sshd.common.AttributeRepository.AttributeKey
import org.apache.sshd.common.config.keys.KeyUtils
import java.net.SocketAddress
import java.security.PublicKey

/** The host key a connection expects, and what it saw. */
class HostKeyCheck(val expected: String?) {
    @Volatile var seen: String? = null
    @Volatile var seenType: String? = null
    val unknown get() = expected == null && seen != null
    val mismatch get() = expected != null && seen != null && seen != expected
}

/**
 * Accepts only the trusted fingerprint of the host. An untrusted host is refused too; the terminal then shows its
 * fingerprint and connects again once an admin accepts it.
 */
object TrustOnFirstUse : ServerKeyVerifier {
    val CHECK = AttributeKey<HostKeyCheck>()

    override fun verifyServerKey(session: ClientSession, remoteAddress: SocketAddress?, serverKey: PublicKey): Boolean {
        val check = session.connectionContext?.getAttribute(CHECK) ?: return false
        check.seen = KeyUtils.getFingerPrint(serverKey)
        check.seenType = KeyUtils.getKeyType(serverKey)
        return check.expected != null && check.seen == check.expected
    }
}
