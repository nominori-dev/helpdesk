package com.nominori.helpdesk.layout.controller.internal

import com.nominori.helpdesk.layout.dto.LayoutDto
import com.nominori.helpdesk.layout.dto.LayoutSaveRequest
import com.nominori.helpdesk.layout.dto.LayoutSelectRequest
import com.nominori.helpdesk.layout.dto.LayoutsDto
import com.nominori.helpdesk.layout.service.LayoutService
import com.nominori.helpdesk.web.InternalApi
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** The signed-in user's UI layouts (ADR-0012). */
@RestController
@RequestMapping("${InternalApi.PREFIX}/layouts")
class LayoutController(private val layouts: LayoutService) {

    @GetMapping
    fun list(auth: Authentication): LayoutsDto = layouts.list(auth.name)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(auth: Authentication, @Valid @RequestBody req: LayoutSaveRequest): LayoutDto =
        layouts.create(auth.name, req.name!!, req.description, req.spec!!)

    /** Selects the layout in use. */
    @PutMapping("/active")
    fun select(auth: Authentication, @Valid @RequestBody req: LayoutSelectRequest): LayoutsDto = layouts.select(auth.name, req.id!!)

    @PutMapping("/{id}")
    fun update(auth: Authentication, @PathVariable id: String, @Valid @RequestBody req: LayoutSaveRequest): LayoutDto =
        layouts.update(auth.name, id, req.name!!, req.description, req.spec!!)

    @DeleteMapping("/{id}")
    fun delete(auth: Authentication, @PathVariable id: String): LayoutsDto = layouts.delete(auth.name, id)
}
