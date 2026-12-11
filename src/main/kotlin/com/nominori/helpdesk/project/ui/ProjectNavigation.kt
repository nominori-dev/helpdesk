package com.nominori.helpdesk.project.ui


import com.nominori.helpdesk.ui.NavContributor
import com.nominori.helpdesk.ui.NavEntry
import com.vaadin.flow.component.icon.VaadinIcon
import org.springframework.stereotype.Component

@Component
class ProjectNavigation : NavContributor {
    override fun entries() = listOf(
        NavEntry("Projects", ProjectsView::class.java, VaadinIcon.FOLDER, "#ffb400", 30, adminOnly = true),
    )
}
