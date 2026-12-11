package com.nominori.helpdesk.project.dto

import java.security.Principal

/** Authenticated reporter: the project that owns the presented API key. */
class ProjectPrincipal(val project: ProjectDto) : Principal {
    override fun getName(): String = project.name
}
