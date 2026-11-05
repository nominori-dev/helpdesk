package com.nominori.helpdesk.security.config

import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component

/** Creates the first admin from config when the user table is empty. */
@Component
class AdminBootstrap(
    private val userService: UserService,
    @Value("\${helpdesk.bootstrap-admin.username:}") private val username: String,
    @Value("\${helpdesk.bootstrap-admin.password:}") private val password: String,
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun run(args: ApplicationArguments) {
        if (userService.count() > 0) return
        check(username.isNotBlank() && password.isNotBlank()) {
            "No users exist: set HELPDESK_ADMIN_USER and HELPDESK_ADMIN_PASSWORD for first start"
        }
        userService.create(username, password, Role.ADMIN)
        log.info("Bootstrap admin '{}' created", username)
    }
}
