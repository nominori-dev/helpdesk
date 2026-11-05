package com.nominori.helpdesk.project.service

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component

@Component
class DefaultProjectInitializer(
    private val service: ProjectService,
    @Value("\${helpdesk.default-project-name:Default}") private val name: String,
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        val hasDefault = service.list().any { it.isDefault }
        if (!hasDefault) service.create(name, isDefault = true)
    }
}
