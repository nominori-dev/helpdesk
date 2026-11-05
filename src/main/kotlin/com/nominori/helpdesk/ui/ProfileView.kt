package com.nominori.helpdesk.ui

import com.nominori.helpdesk.security.UserService
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.html.H3
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.component.textfield.PasswordField
import com.vaadin.flow.router.PageTitle
import com.vaadin.flow.router.Route
import jakarta.annotation.security.PermitAll

@Route("account", layout = MainLayout::class)
@PageTitle("My account | Helpdesk")
@PermitAll
class ProfileView(private val users: UserService) : VerticalLayout() {
    init {
        val current = PasswordField("Current password")
        val next = PasswordField("New password (min 10 chars)")
        val repeat = PasswordField("Repeat new password")
        add(
            H3("Change password for ${currentUsername()}"), current, next, repeat,
            Button("Change password") {
                safely {
                    require(next.value == repeat.value) { "Passwords do not match" }
                    users.changeOwnPassword(currentUsername(), current.value, next.value)
                    current.clear(); next.clear(); repeat.clear()
                    info("Password changed")
                }
            }.apply { addThemeVariants(ButtonVariant.LUMO_PRIMARY) },
        )
        isPadding = true
        width = "420px"
    }
}
