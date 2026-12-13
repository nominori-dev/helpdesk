package com.nominori.helpdesk.ssh

import com.nominori.helpdesk.ssh.service.SshHostService
import org.apache.sshd.common.config.keys.KeyUtils
import org.apache.sshd.common.config.keys.PublicKeyEntry
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.server.command.Command
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.server.shell.ShellFactory
import org.apache.sshd.server.Environment
import org.apache.sshd.server.ExitCallback
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.InputStream
import java.io.OutputStream
import java.net.CookieManager
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.concurrent.CompletionException
import java.util.concurrent.CompletionStage
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * ADR-0009: the terminal authenticates with a key held by the "browser" (here: the test, signing in P1363 format
 * like WebCrypto), trusts host keys on first use, and refuses changed host keys, reused tickets and other origins.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["helpdesk.ssh.enabled=true"])
class SshTerminalTests(@Autowired val hosts: SshHostService) {
    @LocalServerPort var port = 0

    private val json = JsonMapper()
    private val browserKey: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val publicKeyLine = PublicKeyEntry.toString(browserKey.public)

    /** An SSH server that accepts only the browser's key for `deploy` and echoes what is typed. */
    private val sshd = SshServer.setUpDefaultServer().apply {
        host = "127.0.0.1"
        port = 0
        keyPairProvider = SimpleGeneratorHostKeyProvider().apply { algorithm = KeyUtils.EC_ALGORITHM }
        setPublickeyAuthenticator { user, key, _ -> user == "deploy" && KeyUtils.compareKeys(key, browserKey.public) }
        shellFactory = ShellFactory { EchoShell() }
        start()
    }

    @AfterEach
    fun stop() = sshd.stop(true)

    private val http = HttpClient.newBuilder().cookieHandler(CookieManager()).build()
    private val base get() = "http://localhost:$port/internal/api"

    private fun call(method: String, path: String, body: Any? = null): HttpResponse<String> {
        val xsrf = (http.cookieHandler().get() as CookieManager).cookieStore.cookies.firstOrNull { it.name == "XSRF-TOKEN" }?.value ?: ""
        val req = HttpRequest.newBuilder(URI.create("$base$path")).header("X-XSRF-TOKEN", xsrf).header("Content-Type", "application/json")
            .method(method, body?.let { HttpRequest.BodyPublishers.ofString(json.writeValueAsString(it)) } ?: HttpRequest.BodyPublishers.noBody())
            .build()
        return http.send(req, HttpResponse.BodyHandlers.ofString())
    }

    private fun login() {
        call("GET", "/auth/csrf")
        assertEquals(200, call("POST", "/auth/login", mapOf("username" to "admin", "password" to "test-password-123")).statusCode())
        call("GET", "/auth/csrf")
    }

    private fun createHost(): Long {
        val res = call("POST", "/ssh/hosts", mapOf("name" to "box-${System.nanoTime()}", "host" to "127.0.0.1", "port" to sshd.port, "defaultUser" to "deploy"))
        assertEquals(201, res.statusCode(), res.body())
        return json.readTree(res.body()).path("id").asLong()
    }

    private fun ticket(hostId: Long, key: String = publicKeyLine): String {
        val res = call("POST", "/ssh/sessions", mapOf("hostId" to hostId, "publicKey" to key))
        assertEquals(201, res.statusCode(), res.body())
        return json.readTree(res.body()).path("ticket").asString()
    }

    /** The browser side: answers host-key prompts and sign requests, collects output. */
    private inner class Browser(private val acceptHostKey: Boolean = true, private val signer: KeyPair = browserKey) : WebSocket.Listener {
        val control = LinkedBlockingQueue<JsonNode>()
        val output = StringBuffer()
        private val text = StringBuilder()

        override fun onText(ws: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            text.append(data)
            if (last) {
                val msg = json.readTree(text.toString()); text.setLength(0)
                when (msg.path("type").asString()) {
                    "hostkey" -> ws.sendText(json.writeValueAsString(mapOf("type" to "hostkey", "accept" to acceptHostKey)), true)
                    "sign" -> {
                        val sig = Signature.getInstance("SHA256withECDSAinP1363Format").apply {
                            initSign(signer.private); update(Base64.getDecoder().decode(msg.path("data").asString()))
                        }.sign()
                        ws.sendText(json.writeValueAsString(mapOf("type" to "sign-result", "id" to msg.path("id").asInt(), "signature" to Base64.getEncoder().encodeToString(sig))), true)
                    }
                }
                control.add(msg)
            }
            ws.request(1)
            return null
        }

        override fun onBinary(ws: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*>? {
            output.append(Charsets.UTF_8.decode(data))
            ws.request(1)
            return null
        }

        fun await(type: String, state: String? = null): JsonNode {
            while (true) {
                val msg = assertNotNull(control.poll(15, TimeUnit.SECONDS), "no '$type' message")
                if (msg.path("type").asString() == type && (state == null || msg.path("state").asString() == state)) return msg
                if (msg.path("type").asString() == "closed" && type != "closed") error("closed: ${msg.path("reason").asString()}")
            }
        }
    }

    private fun open(ticket: String, listener: Browser, origin: String = "http://localhost:$port"): WebSocket =
        http.newWebSocketBuilder().header("Origin", origin)
            .buildAsync(URI.create("ws://localhost:$port/internal/api/ssh/terminal/$ticket"), listener).join()

    @Test
    fun `terminal signs in the browser, trusts the host key on first use and logs metadata only`() {
        login()
        val hostId = createHost()
        val browser = Browser()
        val ws = open(ticket(hostId), browser)
        browser.await("hostkey")
        browser.await("status", "open")
        ws.sendBinary(ByteBuffer.wrap("hi".toByteArray()), true)
        repeat(100) { if (browser.output.contains("echo:hi")) return@repeat; Thread.sleep(50) }
        assertTrue(browser.output.contains("echo:hi"), browser.output.toString())
        assertNotNull(hosts.get(hostId).hostKeyFingerprint)

        ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye").join()
        Thread.sleep(300)
        val log = json.readTree(call("GET", "/ssh/sessions").body()).first { it.path("remoteUser").asString() == "deploy" }
        assertNotNull(log.path("endedAt").asString(null))

        // the trusted key is used from now on: no prompt the second time
        val again = Browser(acceptHostKey = false)
        open(ticket(hostId), again).also { again.await("status", "open") }.sendClose(WebSocket.NORMAL_CLOSURE, "").join()
    }

    @Test
    fun `changed host keys, refused host keys and unknown browser keys end the terminal`() {
        login()
        val changed = createHost()
        hosts.trustHostKey(changed, "SHA256:somethingElse")
        val b1 = Browser()
        open(ticket(changed), b1)
        assertTrue(b1.await("closed").path("reason").asString().startsWith("Host key changed"))

        val refused = Browser(acceptHostKey = false)
        open(ticket(createHost()), refused)
        assertEquals("Host key not accepted", refused.await("closed").path("reason").asString())

        val stranger = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val b3 = Browser(signer = stranger)
        open(ticket(createHost(), PublicKeyEntry.toString(stranger.public)), b3)
        b3.await("closed")
    }

    @Test
    fun `tickets are single use and same origin only, keys of supported types only`() {
        login()
        val hostId = createHost()
        val t = ticket(hostId)
        assertFailsWith<CompletionException> { open(t, Browser(), origin = "https://evil.example") }
        open(t, Browser()).sendClose(WebSocket.NORMAL_CLOSURE, "").join()
        // second use of the same ticket
        assertFailsWith<CompletionException> { open(t, Browser()) }
        // unsupported key type
        val rsa = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        assertEquals(400, call("POST", "/ssh/sessions", mapOf("hostId" to hostId, "publicKey" to PublicKeyEntry.toString(rsa.public))).statusCode())
    }
}

/** Echoes every byte back prefixed with `echo:`. */
private class EchoShell : Command {
    private lateinit var input: InputStream
    private lateinit var out: OutputStream
    private var exit: ExitCallback? = null
    private var thread: Thread? = null

    override fun setInputStream(i: InputStream) { input = i }
    override fun setOutputStream(o: OutputStream) { out = o }
    override fun setErrorStream(e: OutputStream) {}
    override fun setExitCallback(c: ExitCallback) { exit = c }

    override fun start(channel: ChannelSession, env: Environment) {
        thread = Thread.ofVirtual().start {
            val buf = ByteArray(1024)
            runCatching {
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write("echo:".toByteArray() + buf.copyOf(n)); out.flush()
                }
            }
            exit?.onExit(0)
        }
    }

    override fun destroy(channel: ChannelSession) { thread?.interrupt() }
}
