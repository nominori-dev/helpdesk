package com.nominori.helpdesk.security.controller.internal

import com.nominori.helpdesk.security.dto.ChangeOwnPasswordRequest
import com.nominori.helpdesk.security.dto.CurrentUserDto
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApi
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** The signed-in user's profile and UI settings (theme, palette, language; ADR-0004). */
@RestController
@RequestMapping("${InternalApi.PREFIX}/me")
class MeController(private val users: UserService) {

    @GetMapping
    fun me(auth: Authentication): CurrentUserDto = users.currentUser(auth.name)

    /** Replaces the whole settings object; the body must be a JSON object of at most 16 KB serialized. */
    @PutMapping("/ui-settings")
    fun replaceUiSettings(auth: Authentication, @RequestBody settings: Map<String, Any?>): Map<String, Any?> =
        users.replaceUiSettings(auth.name, settings)

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun changePassword(auth: Authentication, @Valid @RequestBody req: ChangeOwnPasswordRequest) {
        users.changeOwnPassword(auth.name, req.currentPassword!!, req.newPassword!!)
    }
}
