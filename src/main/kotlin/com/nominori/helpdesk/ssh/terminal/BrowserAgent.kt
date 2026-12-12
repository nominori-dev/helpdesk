package com.nominori.helpdesk.ssh.terminal

import org.apache.sshd.agent.SshAgent
import org.apache.sshd.agent.SshAgentFactory
import org.apache.sshd.agent.SshAgentKeyConstraint
import org.apache.sshd.agent.SshAgentServer
import org.apache.sshd.client.session.ClientSession
import org.apache.sshd.common.AttributeRepository.AttributeKey
import org.apache.sshd.common.FactoryManager
import org.apache.sshd.common.channel.ChannelFactory
import org.apache.sshd.common.session.ConnectionService
import org.apache.sshd.common.session.Session
import org.apache.sshd.common.session.SessionContext
import java.security.KeyPair
import java.security.PublicKey
import java.util.AbstractMap.SimpleImmutableEntry

/** Asks the browser to sign: the private key never leaves it (ADR-0009). */
fun interface BrowserSigner {
    /** Returns the raw WebCrypto signature of [data]. */
    fun sign(algo: String, data: ByteArray): ByteArray
}

/** The browser's public key and signer, handed to MINA through the connection context. */
class BrowserIdentity(val publicKey: PublicKey, val signer: BrowserSigner)

/**
 * An `SshAgent` whose only identity is the browser's key. MINA's public-key authentication asks the agent for
 * identities and signatures, so no private key ever exists on the server. Agent forwarding is never offered.
 */
object BrowserAgentFactory : SshAgentFactory {
    val IDENTITY = AttributeKey<BrowserIdentity>()

    override fun getChannelForwardingFactories(manager: FactoryManager?): List<ChannelFactory> = emptyList()

    override fun createClient(session: Session?, manager: FactoryManager?): SshAgent? =
        (session as? ClientSession)?.connectionContext?.getAttribute(IDENTITY)?.let(::BrowserAgent)

    override fun createServer(service: ConnectionService?): SshAgentServer =
        throw UnsupportedOperationException("Agent forwarding is disabled")
}

private class BrowserAgent(private val identity: BrowserIdentity) : SshAgent {
    @Volatile private var open = true

    override fun getIdentities(): Iterable<Map.Entry<PublicKey, String>> =
        listOf(SimpleImmutableEntry(identity.publicKey, "browser"))

    override fun sign(session: SessionContext?, key: PublicKey, algo: String, data: ByteArray): Map.Entry<String, ByteArray> {
        require(key == identity.publicKey) { "Unknown key" }
        return SimpleImmutableEntry(algo, SshKeys.sshSignature(algo, identity.signer.sign(algo, data)))
    }

    override fun addIdentity(key: KeyPair?, comment: String?, vararg constraints: SshAgentKeyConstraint?) =
        throw UnsupportedOperationException()
    override fun removeIdentity(key: PublicKey?) = throw UnsupportedOperationException()
    override fun removeAllIdentities() = throw UnsupportedOperationException()
    override fun isOpen() = open
    override fun close() { open = false }
}
