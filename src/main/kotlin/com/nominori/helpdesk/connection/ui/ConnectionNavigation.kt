package com.nominori.helpdesk.connection.ui


import com.nominori.helpdesk.ui.NavContributor
import com.nominori.helpdesk.ui.NavEntry
import com.vaadin.flow.component.icon.VaadinIcon
import org.springframework.stereotype.Component

@Component
class ConnectionNavigation : NavContributor {
    override fun entries() = listOf(
        NavEntry("Connections", ConnectionsView::class.java, VaadinIcon.CONNECT, "#00b8a9", 40, adminOnly = true),
    )
}
