package com.nominori.helpdesk.project.event

/** Published (synchronously, inside the transaction) just before a project is deleted. */
data class ProjectDeletingEvent(val projectId: Long)
