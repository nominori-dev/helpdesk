package com.nominori.helpdesk.security.ui


import com.nominori.helpdesk.ui.NavContributor
import com.nominori.helpdesk.ui.NavEntry
import com.vaadin.flow.component.icon.VaadinIcon
import org.springframework.stereotype.Component

@Component
class SecurityNavigation : NavContributor {
    override fun entries() = listOf(
        NavEntry("Users", UsersView::class.java, VaadinIcon.USERS, "#3d8bff", 50, adminOnly = true),
        NavEntry("My account", ProfileView::class.java, VaadinIcon.USER, "#ff7a45", 60),
    )
}
