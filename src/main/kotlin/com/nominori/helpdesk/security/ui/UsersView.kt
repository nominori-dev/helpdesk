package com.nominori.helpdesk.security.ui

import com.nominori.helpdesk.security.dto.UserDto
import com.nominori.helpdesk.security.model.Role
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.ui.MainLayout
import com.nominori.helpdesk.ui.badge
import com.nominori.helpdesk.ui.confirm
import com.nominori.helpdesk.ui.currentUsername
import com.nominori.helpdesk.ui.safely
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.checkbox.Checkbox
import com.vaadin.flow.component.combobox.ComboBox
import com.vaadin.flow.component.dialog.Dialog
import com.vaadin.flow.component.grid.Grid
import com.vaadin.flow.component.grid.GridVariant
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.textfield.PasswordField
import com.vaadin.flow.component.textfield.TextField
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import jakarta.annotation.security.RolesAllowed

@Route("users", layout = MainLayout::class)
@PageTitle("Users | Helpdesk")
@RolesAllowed("ADMIN")
class UsersView(private val users: UserService) : VerticalLayout() {
    private val grid = Grid<UserDto>()

    init {
        setSizeFull()
        add(Button("New user", VaadinIcon.PLUS.create()) { openEditor(null) }.apply {
            addThemeVariants(ButtonVariant.LUMO_PRIMARY)
        })
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES)
        grid.addColumn { it.username }.setHeader("Username").setFlexGrow(2)
        grid.addColumn { it.role.name }.setHeader("Role").setFlexGrow(1)
        grid.addComponentColumn { badge(if (it.enabled) "ACTIVE" else "DISABLED", if (it.enabled) "success" else "error") }
            .setHeader("Status").setFlexGrow(0)
        grid.addComponentColumn { u ->
            HorizontalLayout(
                Button("Edit", VaadinIcon.EDIT.create()) { openEditor(u) },
                Button("Delete", VaadinIcon.TRASH.create()) {
                    confirm("Delete user \"${u.username}\"?", "This cannot be undone.") {
                        require(!u.username.equals(currentUsername(), ignoreCase = true)) { "You cannot delete yourself" }
                        users.delete(u.id); load()
                    }
                }.apply { addThemeVariants(ButtonVariant.LUMO_ERROR) },
            )
        }.setHeader("Actions").setFlexGrow(0).setWidth("260px")
        add(grid)
        expand(grid)
        load()
    }

    private fun load() = grid.setItems(users.list())

    private fun openEditor(existing: UserDto?) {
        val dialog = Dialog().apply { headerTitle = if (existing == null) "New user" else "Edit ${existing.username}" }
        val username = TextField("Username").apply { value = existing?.username.orEmpty(); isEnabled = existing == null }
        val password = PasswordField(if (existing == null) "Password (min 10 chars)" else "New password (leave blank to keep)")
        val role = ComboBox<Role>("Role").apply { setItems(Role.entries); value = existing?.role ?: Role.USER }
        val enabled = Checkbox("Enabled", existing?.enabled ?: true)
        dialog.add(VerticalLayout(username, password, role, enabled).apply { isPadding = false })
        dialog.footer.add(
            Button("Cancel") { dialog.close() },
            Button("Save") {
                safely {
                    if (existing == null) {
                        val created = users.create(username.value, password.value, role.value)
                        if (!enabled.value) users.update(created.id, role.value, false)
                    } else {
                        users.update(existing.id, role.value, enabled.value)
                        if (password.value.isNotEmpty()) users.changePassword(existing.username, password.value)
                    }
                    dialog.close(); load()
                }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        dialog.open()
    }
}
