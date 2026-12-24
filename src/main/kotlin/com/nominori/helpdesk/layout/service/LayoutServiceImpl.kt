package com.nominori.helpdesk.layout.service

import com.nominori.helpdesk.layout.dto.LayoutCatalog
import com.nominori.helpdesk.layout.dto.LayoutDto
import com.nominori.helpdesk.layout.dto.LayoutSpec
import com.nominori.helpdesk.layout.dto.LayoutsDto
import com.nominori.helpdesk.layout.dto.MAX_LAYOUT_DESCRIPTION
import com.nominori.helpdesk.layout.dto.MAX_LAYOUT_NAME
import com.nominori.helpdesk.security.service.UserService
import org.springframework.stereotype.Service
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

/** Keeps layouts under the keys `layout` (the selected id) and `layouts` (the user's own) of the user's UI settings. */
@Service
class LayoutServiceImpl(private val users: UserService, private val json: JsonMapper) : LayoutService {

    override fun list(username: String): LayoutsDto = users.managedUiSettings(username).toState().toDto()

    override fun get(username: String, id: String): LayoutDto = list(username).layouts.firstOrNull { it.id == id } ?: throw notFound()

    override fun create(username: String, name: String, description: String?, spec: LayoutSpec, agent: String?): LayoutDto {
        val layout = layout("custom-" + UUID.randomUUID().toString().take(8), name, description, spec, agent)
        change(username) { state ->
            check(state.custom.size < LayoutService.MAX_CUSTOM) { "At most ${LayoutService.MAX_CUSTOM} layouts can be saved. Delete one first." }
            state.copy(custom = state.custom + layout)
        }
        return layout
    }

    override fun update(username: String, id: String, name: String, description: String?, spec: LayoutSpec, agent: String?): LayoutDto {
        require(BuiltInLayouts.find(id) == null) { "Built-in layouts cannot be changed. Save a new layout instead." }
        val layout = layout(id, name, description, spec, agent)
        change(username) { state ->
            if (state.custom.none { it.id == id }) throw notFound()
            state.copy(custom = state.custom.map { if (it.id == id) layout else it })
        }
        return layout
    }

    override fun select(username: String, id: String): LayoutsDto = change(username) { state ->
        if (state.all.none { it.id == id }) throw notFound()
        state.copy(active = id)
    }

    override fun delete(username: String, id: String): LayoutsDto {
        require(BuiltInLayouts.find(id) == null) { "Built-in layouts cannot be deleted" }
        return change(username) { state ->
            if (state.custom.none { it.id == id }) throw notFound()
            state.copy(custom = state.custom.filter { it.id != id })
        }
    }

    private data class State(val active: String, val custom: List<LayoutDto>) {
        val all get() = BuiltInLayouts.all + custom

        /** A selected layout that no longer exists means the default one. */
        fun toDto() = LayoutsDto(active.takeIf { id -> all.any { it.id == id } } ?: BuiltInLayouts.DEFAULT, all)
    }

    private fun change(username: String, change: (State) -> State): LayoutsDto =
        users.changeManagedUiSettings(username) { change(it.toState()).toSettings() }.toState().toDto()

    private fun Map<String, Any?>.toState(): State {
        val custom = json.valueToTree<JsonNode>(this[UserService.LAYOUTS_KEY] ?: emptyList<Any>())
        return State(
            this[UserService.LAYOUT_KEY] as? String ?: BuiltInLayouts.DEFAULT,
            custom.filter { it.path("id").isString }.map {
                LayoutDto(
                    it.path("id").asString(), it.path("name").asString(""), it.path("description").asString("").ifEmpty { null },
                    builtIn = false, agent = it.path("agent").asString("").ifEmpty { null }, spec = LayoutCatalog.read(it.path("spec")),
                )
            },
        )
    }

    private fun State.toSettings(): Map<String, Any?> = mapOf(
        UserService.LAYOUT_KEY to toDto().active,
        UserService.LAYOUTS_KEY to custom.map {
            mapOf("id" to it.id, "name" to it.name, "description" to it.description, "agent" to it.agent, "spec" to it.spec)
        },
    )

    private fun layout(id: String, name: String, description: String?, spec: LayoutSpec, agent: String?): LayoutDto {
        val cleanName = name.oneLine()
        val cleanDescription = description?.oneLine()?.ifEmpty { null }
        require(cleanName.isNotEmpty()) { "name is required" }
        require(cleanName.length <= MAX_LAYOUT_NAME) { "name must not exceed $MAX_LAYOUT_NAME characters" }
        require((cleanDescription?.length ?: 0) <= MAX_LAYOUT_DESCRIPTION) { "description must not exceed $MAX_LAYOUT_DESCRIPTION characters" }
        // Checked like any other input, which also completes the lists: nothing can be left out of a layout.
        val complete = LayoutCatalog.merge(LayoutSpec(), LayoutCatalog.toJson(spec))
        return LayoutDto(id, cleanName, cleanDescription, builtIn = false, agent = agent?.take(100), spec = complete)
    }

    private fun String.oneLine() = replace(Regex("[\\p{Cntrl}\\p{Cf}\\s]+"), " ").trim()

    private fun notFound() = NoSuchElementException("Layout not found")
}
