package com.nominori.helpdesk.ui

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
        listOf(ReportsView::class.java, ProjectsView::class.java, UsersView::class.java, ProfileView::class.java)
            .forEach { assertNotNull(ctx.autowireCapableBeanFactory.createBean(it), it.simpleName) }
    }

    @Test
    fun `pipeline editor constructs`() {
        assertNotNull(ctx.autowireCapableBeanFactory.createBean(PipelineEditorView::class.java))
    }
}
