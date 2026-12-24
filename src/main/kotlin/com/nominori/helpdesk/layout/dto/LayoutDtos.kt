package com.nominori.helpdesk.layout.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

const val MAX_LAYOUT_NAME = 60
const val MAX_LAYOUT_DESCRIPTION = 200

/** A layout the user can select: built in, or saved to their account. */
data class LayoutDto(
    /** Built-in layouts have fixed ids such as `DEFAULT`; the frontend translates their names. */
    val id: String,
    val name: String,
    val description: String?,
    val builtIn: Boolean,
    /** The agent that last saved it, e.g. "Claude Code (alice)"; null when saved in the web UI. */
    val agent: String?,
    val spec: LayoutSpec,
)

/** The user's layouts, built-in ones first, and the id of the one in use. */
data class LayoutsDto(val active: String, val layouts: List<LayoutDto>)

data class LayoutSaveRequest(
    @field:NotBlank @field:Size(max = MAX_LAYOUT_NAME) val name: String?,
    @field:Size(max = MAX_LAYOUT_DESCRIPTION) val description: String? = null,
    @field:NotNull val spec: LayoutSpec?,
)

data class LayoutSelectRequest(@field:NotBlank @field:Size(max = 40) val id: String?)
