package com.nominori.helpdesk.ui

import com.nominori.helpdesk.connection.ui.ConnectionsView
import com.nominori.helpdesk.project.ui.ProjectsView
import com.nominori.helpdesk.report.ui.KanbanView
import com.nominori.helpdesk.report.ui.ReportsView
import com.nominori.helpdesk.security.service.UserService
import com.nominori.helpdesk.security.ui.ProfileView
import com.nominori.helpdesk.security.ui.UsersView
import com.vaadin.flow.component.AttachEvent
import com.vaadin.flow.component.applayout.AppLayout
import com.vaadin.flow.component.applayout.DrawerToggle
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.html.Div
import com.vaadin.flow.component.html.H1
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.icon.Icon
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.sidenav.SideNav
import com.vaadin.flow.component.sidenav.SideNavItem
import com.vaadin.flow.spring.security.AuthenticationContext
import jakarta.annotation.security.PermitAll

@PermitAll
class MainLayout(
    private val authContext: AuthenticationContext,
    private val users: UserService,
) : AppLayout() {
    init {
        val logo = Div(VaadinIcon.BUG.create().apply { setSize("18px") }).apply { addClassName("hd-logo") }
        val title = H1("Helpdesk").apply { addClassName("hd-brand") }
        val brand = HorizontalLayout(logo, title).apply {
            defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER
            isSpacing = true
        }
        val user = Span(currentUsername()).apply { addClassName("hd-user") }
        val logout = Button("Log out", VaadinIcon.SIGN_OUT.create()) { authContext.logout() }
            .apply { addThemeVariants(ButtonVariant.LUMO_TERTIARY) }
        val header = HorizontalLayout(DrawerToggle(), brand, user, logout).apply {
            addClassName("hd-header")
            setWidthFull()
            defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER
            expand(brand)
            style.set("padding-right", "var(--lumo-space-m)")
        }
        addToNavbar(header)

        val nav = SideNav()
        nav.addItem(SideNavItem("Reports", ReportsView::class.java, colored(VaadinIcon.BUG, "#ff318c")))
        nav.addItem(SideNavItem("Board", KanbanView::class.java, colored(VaadinIcon.GRID_BIG, "#7c4dff")))
        if (isAdmin()) {
            nav.addItem(SideNavItem("Projects", ProjectsView::class.java, colored(VaadinIcon.FOLDER, "#ffb400")))
            nav.addItem(SideNavItem("Connections", ConnectionsView::class.java, colored(VaadinIcon.CONNECT, "#00b8a9")))
            nav.addItem(SideNavItem("Users", UsersView::class.java, colored(VaadinIcon.USERS, "#3d8bff")))
        }
        nav.addItem(SideNavItem("My account", ProfileView::class.java, colored(VaadinIcon.USER, "#ff7a45")))
        addToDrawer(nav)
    }

    override fun onAttach(attachEvent: AttachEvent) {
        super.onAttach(attachEvent)
        ThemeSupport.apply(attachEvent.ui, users.preferences(currentUsername()))
    }
}

private fun colored(icon: VaadinIcon, color: String): Icon = icon.create().apply { setColor(color) }
