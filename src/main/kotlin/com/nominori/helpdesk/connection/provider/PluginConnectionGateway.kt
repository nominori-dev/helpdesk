package com.nominori.helpdesk.connection.provider

import com.nominori.helpdesk.connection.dto.ConnectionTypeDto

/**
 * Connection types that installed plugins add (ADR-0013), defined here so `connection` does not depend on `plugin`.
 * Types are named `<plugin key>/<type key>`. Implemented by the plugin slice.
 */
interface PluginConnectionGateway {
    /** Types of enabled plugins, for new connections. */
    fun types(): List<ConnectionTypeDto>

    /** Also answers for disabled plugins, so that their connections can still be listed and edited. */
    fun provider(pluginType: String): ConnectionProvider?
}
