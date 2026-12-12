package com.nominori.demo

import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import kotlin.random.Random

data class Product(val id: Long, val name: String, val price: Double)

/** A shop with realistic noise: variable latency, some 404s, the occasional 500. */
@RestController
@RequestMapping("/api")
class ShopController(private val jdbc: JdbcTemplate) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    fun seed() {
        jdbc.execute("CREATE TABLE IF NOT EXISTS product (id BIGINT PRIMARY KEY, name VARCHAR(100), price DOUBLE)")
        listOf("Coffee beans", "Grinder", "Kettle", "Mug", "Filter papers", "Scale").forEachIndexed { i, n ->
            jdbc.update("MERGE INTO product KEY (id) VALUES (?, ?, ?)", i + 1, n, 4.5 + i * 7)
        }
        log.info("Shop ready with {} products", jdbc.queryForObject("SELECT COUNT(*) FROM product", Long::class.java))
    }

    @GetMapping("/products")
    fun products(): List<Product> {
        work(10, 60)
        return jdbc.query("SELECT id, name, price FROM product ORDER BY id") { rs, _ -> Product(rs.getLong(1), rs.getString(2), rs.getDouble(3)) }
    }

    @GetMapping("/products/{id}")
    fun product(@PathVariable id: Long): Product {
        work(5, 40)
        return jdbc.query("SELECT id, name, price FROM product WHERE id = ?", { rs, _ -> Product(rs.getLong(1), rs.getString(2), rs.getDouble(3)) }, id)
            .firstOrNull() ?: run {
                log.warn("Product {} not found", id)
                throw ResponseStatusException(HttpStatus.NOT_FOUND)
            }
    }

    @PostMapping("/orders")
    fun order(): Map<String, Any> {
        work(40, 250)
        if (Random.nextInt(100) < 4) {
            log.error("Payment provider timed out", IllegalStateException("payment gateway: read timeout after 3000 ms"))
            throw ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "payment failed")
        }
        val id = Random.nextLong(10_000, 99_999)
        log.info("Order {} placed", id)
        return mapOf("orderId" to id, "status" to "PLACED")
    }

    /** Simulated work with an occasional slow outlier, so p95 differs from the average. */
    private fun work(min: Long, max: Long) {
        val ms = if (Random.nextInt(100) < 3) max * 4 else Random.nextLong(min, max)
        log.debug("Handling request for {} ms", ms)
        Thread.sleep(ms)
    }
}
