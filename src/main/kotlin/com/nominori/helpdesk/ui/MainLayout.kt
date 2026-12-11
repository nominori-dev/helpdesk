package com.nominori.helpdesk.ui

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
    private val themes: ThemeProvider,
    contributors: List<NavContributor>,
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
        contributors.flatMap { it.entries() }
            .filter { !it.adminOnly || isAdmin() }
            .sortedBy { it.order }
            .forEach { nav.addItem(SideNavItem(it.label, it.target, colored(it.icon, it.color))) }
        addToDrawer(nav)
    }

    override fun onAttach(attachEvent: AttachEvent) {
        super.onAttach(attachEvent)
        ThemeSupport.apply(attachEvent.ui, themes.themeFor(currentUsername()))
    }
}

private fun colored(icon: VaadinIcon, color: String): Icon = icon.create().apply { setColor(color) }
