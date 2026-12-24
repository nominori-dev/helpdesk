package com.nominori.helpdesk.layout.service

import com.nominori.helpdesk.layout.dto.LayoutDto
import com.nominori.helpdesk.layout.dto.LayoutSpec
import com.nominori.helpdesk.layout.dto.LayoutsDto

/** A user's layouts (ADR-0012): built-in ones and their own, saved with their other UI settings. */
interface LayoutService {
    fun list(username: String): LayoutsDto

    /** Throws [NoSuchElementException] when unknown. */
    fun get(username: String, id: String): LayoutDto

    /** Saves a new layout; [agent] names the AI agent that made it. At most [MAX_CUSTOM] per user (409). */
    fun create(username: String, name: String, description: String?, spec: LayoutSpec, agent: String? = null): LayoutDto

    /** Changes one of the user's own layouts; built-in ones cannot be changed (400). */
    fun update(username: String, id: String, name: String, description: String?, spec: LayoutSpec, agent: String? = null): LayoutDto

    /** Makes a layout the one in use. */
    fun select(username: String, id: String): LayoutsDto

    /** Deletes one of the user's own layouts; when it was in use, the default layout is used again. */
    fun delete(username: String, id: String): LayoutsDto

    companion object {
        const val MAX_CUSTOM = 12
    }
}
