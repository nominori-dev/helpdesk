package com.nominori.helpdesk.plugin

import com.nominori.helpdesk.plugin.dto.PluginIcon
import com.nominori.helpdesk.plugin.dto.PluginManifest
import com.nominori.helpdesk.plugin.dto.PluginPermission
import com.nominori.helpdesk.plugin.dto.UiSlot
import org.junit.jupiter.api.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class PluginManifestTest {
    private val base = """"apiVersion":1,"key":"jira","name":"Jira","version":"1.0""""

    private fun rejected(json: String): String = assertFailsWith<IllegalArgumentException> { PluginManifest.parse(json) }.message!!

    @Test
    fun `reads a manifest and keeps it through storage`() {
        val m = PluginManifest.parse(
            """{$base,"icon":"ticket","permissions":["reports:read"],"events":["report.created"],
              "connections":[{"key":"cloud","label":"Jira Cloud","fields":[{"name":"token","label":"Token","secret":true}]}],
              "steps":[{"key":"create","label":"Create issue","connection":"cloud"}],
              "ui":[{"key":"issues","slot":"report.sidebar","title":"Issues"}]}"""
        )
        assertEquals(PluginIcon.TICKET, m.icon)
        assertEquals(listOf(PluginPermission.REPORTS_READ), m.permissions)
        assertEquals(UiSlot.REPORT_SIDEBAR, m.ui.single().slot)
        assertEquals(m, PluginManifest.stored(m.toJson()))
        assertEquals(setOf("jira/create"), m.stepRefs())
        assertNotEquals(m.digest(), m.copy(permissions = PluginPermission.entries).digest())
    }

    @Test
    fun `names what is wrong`() {
        assertContains(rejected("<html>"), "Invalid manifest")
        assertContains(rejected("null"), "Invalid manifest")
        assertContains(rejected("""{"apiVersion":1,"key":"x1","name":"X"}"""), "version")
        assertContains(rejected("""{$base,"scripts":["a.js"]}"""), "scripts")
        assertContains(rejected("""{$base,"permissions":["users:write"]}"""), "permissions")
        assertContains(rejected("""{$base,"ui":[{"key":"nav","slot":"login","title":"x"}]}"""), "slot")
        assertContains(rejected("""{"apiVersion":2,"key":"jira","name":"Jira","version":"1"}"""), "apiVersion must be 1")
        assertContains(rejected("""{"apiVersion":1,"key":"../x","name":"Jira","version":"1"}"""), "key must match")
        assertContains(rejected("""{$base,"homepage":"javascript:alert(1)"}"""), "homepage")
        assertContains(rejected("""{$base,"events":["report.created"]}"""), "reports:read")
        assertContains(rejected("""{$base,"steps":[{"key":"create","label":"x","connection":"nope"}]}"""), "unknown connection 'nope'")
        assertContains(rejected("""{$base,"steps":[{"key":"create","label":"x","fields":[{"name":"t","label":"T","secret":true}]}]}"""), "secret")
        assertContains(rejected("""{$base,"steps":[{"key":"aa","label":"x"},{"key":"aa","label":"y"}]}"""), "unique")
        val four = (1..4).joinToString(",") { """{"key":"p$it","slot":"page","title":"x"}""" }
        assertContains(rejected("""{$base,"ui":[$four]}"""), "at most 3 ui entries in page")
    }
}
