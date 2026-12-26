package com.nominori.helpdesk.plugin

import com.nominori.helpdesk.plugin.client.PluginClient
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class PluginClientTest {
    /** plugin-sdk/test/plugin.test.ts checks the same value, so both sides stay compatible. */
    @Test
    fun `signs like the SDK verifies`() {
        assertEquals("adafd36ec235c0c7348e62fdca20ddb351032f58c6757440cd3be7f7fdb68d6e", PluginClient.sign("secret", "1700000000", "/steps/create", """{"a":1}"""))
    }
}
