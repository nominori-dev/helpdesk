package com.nominori.demo

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Calls the shop's own API at about `demo.traffic-rps` requests per second, so dashboards have something to show. */
@Component
class TrafficGenerator(
    @Value("\${demo.traffic-rps}") private val rps: Int,
    @Value("\${server.port}") private val port: Int,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val http = HttpClient.newBuilder().executor(Executors.newVirtualThreadPerTaskExecutor()).build()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()

    @EventListener(ApplicationReadyEvent::class)
    fun start() {
        if (rps <= 0) return
        log.info("Traffic generator sending ~{} requests/s", rps)
        scheduler.scheduleAtFixedRate(::send, 1000, 1000L / rps, TimeUnit.MILLISECONDS)
    }

    private fun send() {
        val roll = Random.nextInt(100)
        val req = when {
            roll < 45 -> get("/api/products")
            roll < 80 -> get("/api/products/${Random.nextInt(1, 9)}") // 7 and 8 do not exist
            else -> HttpRequest.newBuilder(uri("/api/orders")).POST(HttpRequest.BodyPublishers.noBody()).build()
        }
        http.sendAsync(req, HttpResponse.BodyHandlers.discarding())
    }

    private fun uri(path: String) = URI.create("http://localhost:$port$path")
    private fun get(path: String) = HttpRequest.newBuilder(uri(path)).GET().build()
}
