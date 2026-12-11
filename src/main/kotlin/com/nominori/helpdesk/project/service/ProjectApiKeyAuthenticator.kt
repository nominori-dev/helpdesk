package com.nominori.helpdesk.project.service

import com.nominori.helpdesk.project.dto.ProjectPrincipal
import com.nominori.helpdesk.security.filter.ApiKeyAuthenticator
import org.springframework.stereotype.Component
import java.security.Principal

/** Plugs project API keys into the security slice's API-key filter. */
@Component
class ProjectApiKeyAuthenticator(private val projects: ProjectService) : ApiKeyAuthenticator {
    override fun authenticate(apiKey: String): Principal? = projects.findByApiKey(apiKey)?.let(::ProjectPrincipal)
}
