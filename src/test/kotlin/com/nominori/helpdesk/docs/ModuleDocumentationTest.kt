package com.nominori.helpdesk.docs

import com.nominori.helpdesk.HelpdeskApplication
import org.junit.jupiter.api.Test
import org.springframework.modulith.core.ApplicationModules
import org.springframework.modulith.docs.Documenter
import kotlin.test.assertTrue

/** Generates C4/PlantUML diagrams of the feature slices into build/spring-modulith-docs. Also verifies module boundaries. */
class ModuleDocumentationTest {
    private val modules = ApplicationModules.of(HelpdeskApplication::class.java)

    @Test
    fun `detects feature slices as modules`() {
        assertTrue(modules.stream().count() > 0)
    }

    @Test
    fun `slices respect module boundaries`() {
        modules.verify()
    }

    @Test
    fun `writes module diagrams`() {
        Documenter(modules).writeDocumentation()
    }
}
