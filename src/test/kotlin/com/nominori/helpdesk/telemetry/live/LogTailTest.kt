package com.nominori.helpdesk.telemetry.live

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LogTailTest {
    @Volatile private var file = ""
    private val seenAuth = mutableListOf<String?>()

    /** Serves [file] like Spring Boot's /actuator/logfile, honouring single byte ranges. */
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/actuator/logfile") { ex ->
            seenAuth += ex.requestHeaders.getFirst("Authorization")
            val bytes = file.toByteArray()
            val range = ex.requestHeaders.getFirst("Range")?.removePrefix("bytes=")
            val (start, end) = when {
                range == null -> 0 to bytes.size
                range.startsWith("-") -> maxOf(0, bytes.size - range.drop(1).toInt()) to bytes.size
                else -> range.substringBefore('-').toInt() to bytes.size
            }
            if (range != null && start >= bytes.size) {
                ex.responseHeaders.add("Content-Range", "bytes */${bytes.size}")
                ex.sendResponseHeaders(416, -1)
                ex.close()
                return@createContext
            }
            val part = bytes.copyOfRange(start, end)
            if (range != null) ex.responseHeaders.add("Content-Range", "bytes $start-${end - 1}/${bytes.size}")
            ex.sendResponseHeaders(if (range != null) 206 else 200, part.size.toLong())
            ex.responseBody.use { it.write(part) }
        }
        start()
    }

    @AfterTest
    fun stop() = server.stop(0)

    @Test
    fun `tails new lines, keeps partial lines and restarts after rotation`() {
        val tail = LogTail(AppClient("Bearer t"), "http://127.0.0.1:${server.address.port}/actuator/logfile")
        file = "2026 INFO started\n2026 WARN slow\n"
        assertEquals(listOf("INFO", "WARN"), tail.poll().map { it.level })

        assertTrue(tail.poll().isEmpty()) // 416: nothing new
        file += "2026 ERROR boom\npartial"
        assertEquals(listOf("2026 ERROR boom"), tail.poll().map { it.text })
        file += " line done\n"
        assertEquals(listOf("partial line done"), tail.poll().map { it.text })

        file = "fresh\n" // rotated: shorter than our offset
        assertTrue(tail.poll().isEmpty())
        assertEquals(listOf("fresh"), tail.poll().map { it.text })
        assertEquals("Bearer t", seenAuth.first())
    }

    @Test
    fun `authorization header from a token`() {
        assertEquals("Bearer abc", AppClient.authorization(" abc "))
        assertEquals("Basic dXNlcjpwdw==", AppClient.authorization("Basic dXNlcjpwdw=="))
        assertEquals(null, AppClient.authorization(""))
    }
}
