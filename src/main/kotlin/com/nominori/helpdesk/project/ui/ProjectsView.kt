package com.nominori.helpdesk.project.ui

import com.nominori.helpdesk.project.dto.ProjectDto
import com.nominori.helpdesk.project.service.ProjectService
import com.nominori.helpdesk.ui.MainLayout
import com.nominori.helpdesk.ui.confirm
import com.nominori.helpdesk.ui.safely
import com.nominori.helpdesk.ui.showApiKeyOnce
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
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

@Route("projects", layout = MainLayout::class)
@PageTitle("Projects | Helpdesk")
@RolesAllowed("ADMIN")
class ProjectsView(private val projects: ProjectService) : VerticalLayout() {
    private val grid = Grid<ProjectDto>()

    init {
        setSizeFull()
        add(
            Paragraph(
                "Each project has its own API key and pipeline. Reports for unknown project names go to the " +
                    "Default project, where they are handled manually."
            ),
            Button("New project", VaadinIcon.PLUS.create()) { openCreate() }.apply {
                addThemeVariants(ButtonVariant.LUMO_PRIMARY)
            },
        )
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES)
        grid.addColumn { it.name + if (it.isDefault) "  (default)" else "" }.setHeader("Name").setFlexGrow(2)
        grid.addComponentColumn { p ->
            HorizontalLayout(
                Button("Pipeline", VaadinIcon.CONNECT.create()) {
                    ui.ifPresent { it.navigate("pipeline/${p.id}") }
                }.apply { isEnabled = !p.isDefault },
                Button("Rotate key", VaadinIcon.KEY.create()) {
                    confirm("Rotate API key?", "The old key stops working immediately.", "Rotate") {
                        val issued = projects.rotateKey(p.id)
                        showApiKeyOnce(p.name, issued.apiKey)
                    }
                },
                Button("Delete", VaadinIcon.TRASH.create()) {
                    confirm("Delete \"${p.name}\"?", "Its pipeline is removed and its reports move to Default.") {
                        projects.delete(p.id); load()
                    }
                }.apply { addThemeVariants(ButtonVariant.LUMO_ERROR); isEnabled = !p.isDefault },
            )
        }.setHeader("Actions").setFlexGrow(0).setWidth("420px")
        add(grid)
        expand(grid)
        load()
    }

    private fun load() = grid.setItems(projects.list())

    private fun openCreate() {
        val dialog = Dialog().apply { headerTitle = "New project" }
        val name = TextField("Project name").apply { setWidthFull(); isRequired = true }
        dialog.add(name)
        dialog.footer.add(
            Button("Cancel") { dialog.close() },
            Button("Create") {
                safely {
                    val issued = projects.create(name.value)
                    dialog.close()
                    load()
                    showApiKeyOnce(issued.project.name, issued.apiKey)
                }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        dialog.open()
        name.focus()
    }
}
