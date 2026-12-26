package com.nominori.helpdesk.web

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import org.springdoc.core.customizers.OperationCustomizer
import org.springdoc.core.models.GroupedOpenApi
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.info.BuildProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * OpenAPI groups (ADR-0002): `public` and `plugin` (ADR-0013) are published contracts, `internal` feeds the generated
 * frontend client.
 */
@Configuration
class OpenApiConfig {
    /** Title and release version (from build-info; `dev` when started without a Gradle build). */
    @Bean
    fun openApi(build: ObjectProvider<BuildProperties>): OpenAPI =
        OpenAPI().info(Info().title("Helpdesk API").version(build.ifAvailable?.version ?: "dev"))

    @Bean
    fun publicApi(): GroupedOpenApi = GroupedOpenApi.builder().group("public")
        .pathsToMatch("${InternalApi.PUBLIC_PREFIX}/**").pathsToExclude("${InternalApi.PLUGIN_PREFIX}/**").addOperationCustomizer(stableOperationIds).build()

    @Bean
    fun pluginApi(): GroupedOpenApi = GroupedOpenApi.builder().group("plugin")
        .pathsToMatch("${InternalApi.PLUGIN_PREFIX}/**").addOperationCustomizer(stableOperationIds).build()

    @Bean
    fun internalApi(): GroupedOpenApi = GroupedOpenApi.builder().group("internal")
        .pathsToMatch("${InternalApi.PREFIX}/**").addOperationCustomizer(stableOperationIds).build()

    private companion object {
        /**
         * `<resource>_<method>` ids and one tag per controller, e.g. `report_list` for `InternalReportController.list`.
         * Springdoc's defaults (`list_4`) change whenever a controller is added, which would rename generated client
         * functions; these only change when a controller or method is renamed.
         */
        val stableOperationIds = OperationCustomizer { operation, handler ->
            val resource = handler.beanType.simpleName.removeSuffix("Controller").removePrefix("Internal")
                .replaceFirstChar { it.lowercase() }
            operation.operationId = "${resource}_${handler.method.name}"
            operation.tags = listOf(resource)
            operation
        }
    }
}
