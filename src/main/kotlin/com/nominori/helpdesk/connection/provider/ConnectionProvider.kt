package com.nominori.helpdesk.connection.provider

import com.nominori.helpdesk.connection.dto.ActionResult
import com.nominori.helpdesk.connection.dto.FieldSpec
import com.nominori.helpdesk.connection.model.ConnectionType

/** Implement + register as a Spring bean to support a new kind of connection. */
interface ConnectionProvider {
    val type: ConnectionType
    val fields: List<FieldSpec>

    /** One-line, secret-free description for list views. [values] are the decrypted values. */
    fun summary(values: Map<String, String>): String

    /** Verifies the credentials without side effects where the remote system allows it. */
    fun test(values: Map<String, String>): ActionResult
}
