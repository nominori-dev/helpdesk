package com.nominori.helpdesk.plugin.controller.internal

import com.nominori.helpdesk.plugin.client.PluginCallException
import com.nominori.helpdesk.plugin.dto.PluginUiDto
import com.nominori.helpdesk.plugin.dto.PluginUiRequest
import com.nominori.helpdesk.plugin.dto.PluginViewDto
import com.nominori.helpdesk.plugin.service.PluginUiService
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApi
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.security.core.Authentication
import org.springframework.web.ErrorResponseException
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** What plugins add to the web UI (ADR-0013). */
@RestController
@RequestMapping("${InternalApi.PREFIX}/plugin-ui")
class PluginUiController(private val ui: PluginUiService, private val users: UserService) {

    /** Every place plugins fill for the signed-in user. */
    @GetMapping
    fun list(auth: Authentication): List<PluginUiDto> = ui.contributions(user(auth))

    /** The plugin's view, or its view after an action. 502 when the plugin fails; only admins learn why. */
    @PostMapping("/{plugin}/{key}")
    fun render(auth: Authentication, @PathVariable plugin: String, @PathVariable key: String, @RequestBody req: PluginUiRequest): PluginViewDto {
        val user = user(auth)
        try {
            return ui.render(plugin, key, user, req)
        } catch (e: PluginCallException) {
            val detail = if (user.role == Role.ADMIN) e.message else null
            throw ErrorResponseException(HttpStatus.BAD_GATEWAY, ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, detail ?: "The plugin did not respond"), e)
        }
    }

    private fun user(auth: Authentication) = users.findByUsername(auth.name) ?: throw NoSuchElementException("User not found")
}
