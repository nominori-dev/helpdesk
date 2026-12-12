package com.nominori.demo

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.security.MessageDigest

/** Actuator endpoints answer only to `Authorization: Bearer <demo.actuator-token>`, as a real app's should. */
@Component
class ActuatorTokenFilter(@Value("\${demo.actuator-token}") token: String) : OncePerRequestFilter() {
    private val expected = "Bearer $token".toByteArray()

    override fun shouldNotFilter(request: HttpServletRequest) = !request.requestURI.startsWith("/actuator")

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        val given = (req.getHeader("Authorization") ?: "").toByteArray()
        if (MessageDigest.isEqual(given, expected)) chain.doFilter(req, res)
        else res.sendError(HttpServletResponse.SC_UNAUTHORIZED)
    }
}
