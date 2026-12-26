package com.nominori.helpdesk.security.filter

import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.http.HttpServletRequestWrapper
import java.io.IOException
import java.security.Principal
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Resolves an API key to the principal it authenticates, or null if the key is unknown.
 * Implemented by the slice that owns the keys, so `security` does not depend on it.
 */
fun interface ApiKeyAuthenticator {
    fun authenticate(apiKey: String): Principal?
}

/** Counts a request body's bytes and fails once [limit] is exceeded, so chunked uploads cannot dodge the Content-Length check. */
private class LimitedRequest(req: HttpServletRequest, private val limit: Long) : HttpServletRequestWrapper(req) {
    override fun getInputStream(): ServletInputStream {
        val delegate = super.getInputStream()
        return object : ServletInputStream() {
            private var read = 0L
            private fun count(n: Int): Int {
                if (n > 0) read += n
                if (read > limit) throw IOException("Request body exceeds $limit bytes")
                return n
            }
            override fun read() = delegate.read().also { if (it >= 0) count(1) }
            override fun read(b: ByteArray, off: Int, len: Int) = count(delegate.read(b, off, len)).let { if (it < 0) -1 else it }
            override fun isFinished() = delegate.isFinished
            override fun isReady() = delegate.isReady
            override fun setReadListener(l: ReadListener) = delegate.setReadListener(l)
        }
    }
}

/**
 * Authenticates machine clients by a key and limits their request bodies. The defaults are those of the report API;
 * the plugin API (ADR-0013) reads another header and grants other authorities.
 */
class ApiKeyFilter(
    private val authenticator: ApiKeyAuthenticator,
    private val failures: AttemptLimiter = AttemptLimiter(maxFailures = 20, windowMillis = 60_000),
    private val credential: (HttpServletRequest) -> String? = { it.getHeader("X-Api-Key") },
    private val authorities: (Principal) -> List<String> = { listOf("ROLE_REPORTER") },
) : OncePerRequestFilter() {

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        if (req.contentLengthLong > MAX_BODY_BYTES) {
            res.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE)
            return
        }
        val client = req.remoteAddr
        if (failures.isBlocked(client)) {
            res.setHeader("Retry-After", "60")
            res.sendError(429)
            return
        }
        val key = credential(req)
        val principal = key?.takeIf { it.isNotBlank() }?.let(authenticator::authenticate)
        if (principal == null) failures.recordFailure(client)
        if (principal != null) {
            SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(
                principal, null, authorities(principal).map(::SimpleGrantedAuthority)
            )
        }
        chain.doFilter(LimitedRequest(req, MAX_BODY_BYTES), res)
    }

    companion object {
        const val MAX_BODY_BYTES = 512L * 1024
    }
}
