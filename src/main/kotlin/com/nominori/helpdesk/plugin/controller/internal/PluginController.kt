package com.nominori.helpdesk.plugin.controller.internal

import com.nominori.helpdesk.plugin.dto.PluginCredentialsDto
import com.nominori.helpdesk.plugin.dto.PluginDto
import com.nominori.helpdesk.plugin.dto.PluginPreviewDto
import com.nominori.helpdesk.plugin.service.PluginService
import com.nominori.helpdesk.web.InternalApi
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class PluginPreviewRequest(@field:NotBlank val url: String?)

/** [digest] is that of the preview the admin approved. */
data class PluginInstallRequest(@field:NotBlank val url: String?, @field:NotBlank val digest: String?, val projectIds: List<Long>? = null)

data class PluginUpdateRequest(@field:NotBlank val url: String?, @field:NotBlank val digest: String?)

data class PluginSettingsRequest(@field:NotNull val enabled: Boolean?, val projectIds: List<Long>? = null)

/** Installed plugins (ADR-0013), admin-only. */
@RestController
@RequestMapping("${InternalApi.PREFIX}/plugins")
@PreAuthorize("hasRole('ADMIN')")
class PluginController(private val plugins: PluginService) {

    @GetMapping
    fun list(): List<PluginDto> = plugins.list()

    /** Reads the manifest at an address, for review before installing or updating. */
    @PostMapping("/preview")
    fun preview(@Valid @RequestBody req: PluginPreviewRequest): PluginPreviewDto = plugins.preview(req.url!!)

    /** The answer carries the token and the signing secret, which are shown only once. 409 when the plugin changed since the preview. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun install(@Valid @RequestBody req: PluginInstallRequest): PluginCredentialsDto = plugins.install(req.url!!, req.digest!!, req.projectIds)

    /** Takes over the plugin's current manifest, after a preview. */
    @PutMapping("/{key}")
    fun update(@PathVariable key: String, @Valid @RequestBody req: PluginUpdateRequest): PluginDto = plugins.update(key, req.url!!, req.digest!!)

    @PutMapping("/{key}/settings")
    fun configure(@PathVariable key: String, @Valid @RequestBody req: PluginSettingsRequest): PluginDto =
        plugins.configure(key, req.enabled!!, req.projectIds)

    /** New token and signing secret; the old ones stop working. */
    @PostMapping("/{key}/credentials")
    fun rotate(@PathVariable key: String): PluginCredentialsDto = plugins.rotate(key)

    /** 409 while connections or pipeline steps use the plugin. */
    @DeleteMapping("/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun uninstall(@PathVariable key: String) = plugins.uninstall(key)
}
