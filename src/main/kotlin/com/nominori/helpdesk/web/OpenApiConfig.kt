package com.nominori.helpdesk.web

import org.springdoc.core.models.GroupedOpenApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** Two OpenAPI groups (ADR-0002): `public` is the published contract, `internal` feeds the generated frontend client. */
@Configuration
class OpenApiConfig {
    @Bean
    fun publicApi(): GroupedOpenApi = GroupedOpenApi.builder().group("public")
        .pathsToMatch("${InternalApi.PUBLIC_PREFIX}/**").build()

    @Bean
    fun internalApi(): GroupedOpenApi = GroupedOpenApi.builder().group("internal")
        .pathsToMatch("${InternalApi.PREFIX}/**").build()
}
