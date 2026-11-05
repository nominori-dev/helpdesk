package com.nominori.helpdesk.connection.event

/** Published (synchronously) before a connection is deleted; listeners veto by throwing IllegalArgumentException. */
data class ConnectionDeletingEvent(val connectionId: Long)
