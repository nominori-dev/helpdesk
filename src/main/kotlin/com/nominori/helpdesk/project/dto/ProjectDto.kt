package com.nominori.helpdesk.project.dto

import com.nominori.helpdesk.project.model.Project

data class ProjectDto(val id: Long, val name: String, val isDefault: Boolean)

/** A project together with its plaintext API key. The key is only available at creation/rotation time. */
data class IssuedKeyDto(val project: ProjectDto, val apiKey: String)

fun Project.toDto() = ProjectDto(id!!, name, isDefault)
