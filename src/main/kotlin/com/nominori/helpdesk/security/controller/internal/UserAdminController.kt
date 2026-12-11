package com.nominori.helpdesk.security.controller.internal

import com.nominori.helpdesk.security.dto.CreateUserRequest
import com.nominori.helpdesk.security.dto.SetPasswordRequest
import com.nominori.helpdesk.security.dto.UserDto
import com.nominori.helpdesk.security.dto.UserPatchRequest
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.web.InternalApi
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.net.URI

/** User management for admins. Service rules apply (e.g. the last active admin cannot be demoted or deleted). */
@RestController
@RequestMapping("${InternalApi.PREFIX}/users")
@PreAuthorize("hasRole('ADMIN')")
class UserAdminController(private val users: UserService) {

    @GetMapping
    fun list(): List<UserDto> = users.list()

    @GetMapping("/{id}")
    fun get(@PathVariable id: Long): UserDto = users.get(id)

    @PostMapping
    fun create(@Valid @RequestBody req: CreateUserRequest): ResponseEntity<UserDto> {
        val created = users.create(req.username!!, req.password!!, req.role!!)
        return ResponseEntity.created(URI("${InternalApi.PREFIX}/users/${created.id}")).body(created)
    }

    @PatchMapping("/{id}")
    fun patch(@PathVariable id: Long, @RequestBody req: UserPatchRequest): UserDto {
        val current = users.get(id)
        users.update(id, req.role ?: current.role, req.enabled ?: current.enabled)
        return users.get(id)
    }

    @PostMapping("/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun setPassword(@PathVariable id: Long, @Valid @RequestBody req: SetPasswordRequest) {
        users.resetPassword(id, req.password!!)
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: Long) {
        users.delete(id)
    }
}
