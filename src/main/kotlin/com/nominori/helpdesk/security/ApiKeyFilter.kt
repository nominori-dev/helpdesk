package com.nominori.helpdesk.security

import com.nominori.helpdesk.project.Project
import com.nominori.helpdesk.project.ProjectService
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

/** Authenticated reporter: the project that owns the presented API key. */
class ProjectPrincipal(val project: Project)

class ApiKeyFilter(private val projects: ProjectService) : OncePerRequestFilter() {

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        if (req.contentLengthLong > MAX_BODY_BYTES) {
            res.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE)
            return
        }
        val key = req.getHeader("X-Api-Key")
        val project = key?.takeIf { it.isNotBlank() }?.let(projects::findByApiKey)
        if (project != null) {
            SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(
                ProjectPrincipal(project), null, listOf(SimpleGrantedAuthority("ROLE_REPORTER"))
            )
        }
        chain.doFilter(req, res)
    }

    companion object {
        const val MAX_BODY_BYTES = 512L * 1024
    }
}
