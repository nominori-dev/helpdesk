package com.nominori.helpdesk.web

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import kotlin.test.assertTrue

/** ADR-0001: controllers in `<slice>/controller/internal` map only under /internal/api, all others never do. */
@SpringBootTest
class ControllerPathConventionTest(
    @Autowired @Qualifier("requestMappingHandlerMapping") val mapping: RequestMappingHandlerMapping,
) {
    @Test
    fun `internal and public controllers stay on their own prefix`() {
        val violations = mapping.handlerMethods.flatMap { (info, method) ->
            val type = method.beanType
            if (!type.packageName.startsWith("com.nominori.helpdesk")) return@flatMap emptyList()
            val internal = type.packageName.contains(".controller.internal")
            info.patternValues.filter { it.startsWith(InternalApi.PREFIX) != internal }
                .map { "${type.simpleName}: $it" }
        }
        assertTrue(violations.isEmpty(), "Controllers on the wrong API prefix: $violations")
    }
}
