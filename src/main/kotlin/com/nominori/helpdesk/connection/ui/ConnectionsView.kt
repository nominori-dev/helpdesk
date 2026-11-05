package com.nominori.helpdesk.connection.ui

import com.nominori.helpdesk.connection.dto.ConnectionDto
import com.nominori.helpdesk.connection.dto.ConnectionSaveRequest
import com.nominori.helpdesk.connection.model.ConnectionType
import com.nominori.helpdesk.connection.service.ConnectionService
import com.nominori.helpdesk.ui.FieldForm
import com.nominori.helpdesk.ui.MainLayout
import com.nominori.helpdesk.ui.confirm
import com.nominori.helpdesk.ui.error
import com.nominori.helpdesk.ui.info
import com.nominori.helpdesk.ui.safely
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.dialog.Dialog
import com.vaadin.flow.component.grid.Grid
import com.vaadin.flow.component.grid.GridVariant
import com.vaadin.flow.component.html.Paragraph
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.textfield.TextField
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import jakarta.annotation.security.RolesAllowed

@Route("connections", layout = MainLayout::class)
@PageTitle("Connections | Helpdesk")
@RolesAllowed("ADMIN")
class ConnectionsView(private val connections: ConnectionService) : VerticalLayout() {
    private val grid = Grid<ConnectionDto>()

    init {
        setSizeFull()
        add(
            Paragraph(
                "Connections hold the credentials and endpoints of external systems (GitHub, GitLab, custom HTTP). " +
                    "Create as many as you need — e.g. one per token scope or account — and pick one in each pipeline step."
            ),
            Button("New connection", VaadinIcon.PLUS.create()) { openEditor(null) }
                .apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES)
        grid.addColumn { it.name }.setHeader("Name").setFlexGrow(2)
        grid.addColumn { it.type.label }.setHeader("Type").setFlexGrow(1)
        grid.addColumn { it.summary }.setHeader("Endpoint").setFlexGrow(2)
        grid.addColumn { it.description.orEmpty() }.setHeader("Description").setFlexGrow(2)
        grid.addComponentColumn { c ->
            HorizontalLayout(
                Button("Test", VaadinIcon.FLASK.create()) { runTest(c.id, c.type, emptyMap()) },
                Button("Edit", VaadinIcon.EDIT.create()) { openEditor(c) },
                Button("Delete", VaadinIcon.TRASH.create()) {
                    confirm("Delete \"${c.name}\"?", "Fails if a pipeline step still uses it.") {
                        connections.delete(c.id); load()
                    }
                }.apply { addThemeVariants(ButtonVariant.LUMO_ERROR) },
            )
        }.setHeader("Actions").setFlexGrow(0).setWidth("380px")
        add(grid)
        expand(grid)
        load()
    }

    private fun load() = grid.setItems(connections.list())

    private fun runTest(id: Long?, type: ConnectionType, values: Map<String, String>) = safely {
        val r = connections.test(id, type, values)
        if (r.success) info("OK: ${r.message}") else error("Failed: ${r.message}")
    }

    private fun openEditor(existing: ConnectionDto?) {
        val dialog = Dialog().apply {
            headerTitle = if (existing == null) "New connection" else "Edit ${existing.name}"
            width = "640px"
            maxWidth = "95vw"
        }
        val name = TextField("Name").apply {
            value = existing?.name.orEmpty(); setWidthFull(); isRequired = true
            placeholder = "e.g. GitHub – acme org (issues:write)"
        }
        val description = TextField("Description (optional)").apply { value = existing?.description.orEmpty(); setWidthFull() }
        val type = ComboBox<ConnectionType>("Type").apply {
            setItems(ConnectionType.entries)
            setItemLabelGenerator { it.label }
            isAllowCustomValue = false
            value = existing?.type ?: ConnectionType.GITHUB
            isEnabled = existing == null
            setWidthFull()
        }
        val formHolder = VerticalLayout().apply { isPadding = false }
        var form: FieldForm? = null
        fun render(t: ConnectionType) {
            formHolder.removeAll()
            form = FieldForm(connections.fields(t), existing?.takeIf { it.type == t }?.values.orEmpty(), existing != null)
                .also { formHolder.add(it.layout) }
        }
        type.addValueChangeListener { it.value?.let(::render) }
        render(type.value)

        dialog.add(VerticalLayout(name, type, description, formHolder).apply { isPadding = false })
        dialog.footer.add(
            Button("Test", VaadinIcon.FLASK.create()) { runTest(existing?.id, type.value, form!!.values()) },
            Button("Cancel") { dialog.close() },
            Button("Save") {
                safely {
                    connections.save(
                        ConnectionSaveRequest(existing?.id, name.value, type.value, description.value, form!!.values())
                    )
                    dialog.close(); load()
                }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        dialog.open()
        name.focus()
    }
}
