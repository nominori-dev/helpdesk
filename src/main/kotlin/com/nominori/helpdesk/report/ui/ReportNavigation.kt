package com.nominori.helpdesk.report.ui


import com.nominori.helpdesk.ui.NavContributor
import com.nominori.helpdesk.ui.NavEntry
import com.vaadin.flow.component.icon.VaadinIcon
import org.springframework.stereotype.Component

@Component
class ReportNavigation : NavContributor {
    override fun entries() = listOf(
        NavEntry("Reports", ReportsView::class.java, VaadinIcon.BUG, "#ff318c", 10),
        NavEntry("Board", KanbanView::class.java, VaadinIcon.GRID_BIG, "#7c4dff", 20),
    )
}
