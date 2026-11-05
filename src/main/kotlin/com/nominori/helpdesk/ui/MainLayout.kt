package com.nominori.helpdesk.ui

import com.vaadin.flow.component.applayout.AppLayout
import com.vaadin.flow.component.applayout.DrawerToggle
import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.button.ButtonVariant
import com.vaadin.flow.component.html.H1
import com.vaadin.flow.component.icon.VaadinIcon
import com.vaadin.flow.component.orderedlayout.FlexComponent
import com.vaadin.flow.component.orderedlayout.HorizontalLayout
import com.vaadin.flow.component.sidenav.SideNav
import com.vaadin.flow.component.sidenav.SideNavItem
import com.vaadin.flow.spring.security.AuthenticationContext
import jakarta.annotation.security.PermitAll

@PermitAll
class MainLayout(private val authContext: AuthenticationContext) : AppLayout() {
    init {
        val title = H1("Helpdesk").apply {
            style.set("font-size", "var(--lumo-font-size-l)").set("margin", "0")
        }
        val logout = Button("Log out (${currentUsername()})", VaadinIcon.SIGN_OUT.create()) { authContext.logout() }
            .apply { addThemeVariants(ButtonVariant.LUMO_TERTIARY) }
        val header = HorizontalLayout(DrawerToggle(), title, logout).apply {
            setWidthFull()
            defaultVerticalComponentAlignment = FlexComponent.Alignment.CENTER
            expand(title)
            style.set("padding-right", "var(--lumo-space-m)")
        }
        addToNavbar(header)

        val nav = SideNav()
        nav.addItem(SideNavItem("Reports", ReportsView::class.java, VaadinIcon.BUG.create()))
        if (isAdmin()) {
            nav.addItem(SideNavItem("Projects", ProjectsView::class.java, VaadinIcon.FOLDER.create()))
            nav.addItem(SideNavItem("Users", UsersView::class.java, VaadinIcon.USERS.create()))
        }
        nav.addItem(SideNavItem("My account", ProfileView::class.java, VaadinIcon.USER.create()))
        addToDrawer(nav)
    }
}
