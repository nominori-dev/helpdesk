package com.nominori.helpdesk.ui

import com.nominori.helpdesk.connection.ui.ConnectionsView
import com.nominori.helpdesk.pipeline.ui.PipelineEditorView
import com.nominori.helpdesk.project.ui.ProjectsView
import com.nominori.helpdesk.report.ui.KanbanView
import com.nominori.helpdesk.report.ui.ReportsView
import com.nominori.helpdesk.security.ui.ProfileView
import com.nominori.helpdesk.security.ui.UsersView
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationContext
import org.springframework.security.test.context.support.WithMockUser
import kotlin.test.assertNotNull

/** Views are wired by Vaadin per navigation; this just proves they can be constructed with real services. */
@SpringBootTest
@WithMockUser(username = "admin", roles = ["ADMIN"])
class UiSmokeTests(@Autowired val ctx: ApplicationContext) {
    @Test
    fun `views construct`() {
        listOf(
            ReportsView::class.java, KanbanView::class.java, ProjectsView::class.java, UsersView::class.java,
            ProfileView::class.java, ConnectionsView::class.java, PipelineEditorView::class.java,
        ).forEach { assertNotNull(ctx.autowireCapableBeanFactory.createBean(it), it.simpleName) }
    }
}
