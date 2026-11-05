package com.nominori.helpdesk.security.filter

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.http.HttpServletRequestWrapper
import java.io.IOException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

/** Authenticated reporter: the project that owns the presented API key. */
class ProjectPrincipal(val project: ProjectDto)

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

class ApiKeyFilter(
    private val projects: ProjectService,
    private val failures: AttemptLimiter = AttemptLimiter(maxFailures = 20, windowMillis = 60_000),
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
        val key = req.getHeader("X-Api-Key")
        val project = key?.takeIf { it.isNotBlank() }?.let(projects::findByApiKey)
        if (project == null) failures.recordFailure(client)
        if (project != null) {
            SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(
                ProjectPrincipal(project), null, listOf(SimpleGrantedAuthority("ROLE_REPORTER"))
            )
        }
        chain.doFilter(LimitedRequest(req, MAX_BODY_BYTES), res)
    }

    companion object {
        const val MAX_BODY_BYTES = 512L * 1024
    }
}
