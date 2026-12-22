package com.nominori.helpdesk.security.event

/** Published (synchronously, inside the transaction) when a user's password was changed or reset. */
data class PasswordChangedEvent(val userId: Long)
