package com.nominori.helpdesk.web.controller.internal

import io.swagger.v3.oas.annotations.Hidden
import com.nominori.helpdesk.web.InternalApi
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpMethod
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.resource.NoResourceFoundException

/**
 * Unknown internal API paths answer a 404 ProblemDetail. Without this, Spring MVC hands them to Vaadin's catch-all
 * forwarding controller, which renders a UI page instead of JSON. Specific mappings always win over this pattern.
 */
@Hidden
@RestController
class InternalApiFallbackController {
    @RequestMapping("${InternalApi.PREFIX}/**")
    fun notFound(request: HttpServletRequest): Nothing =
        throw NoResourceFoundException(HttpMethod.valueOf(request.method), request.requestURI, "No such internal API endpoint")
}
