package com.nominori.helpdesk.mcp

import com.nominori.helpdesk.mcp.dto.cutMiddle
import com.nominori.helpdesk.mcp.service.OAuthService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OAuthRedirectTest {
    @Test
    fun `parameters are encoded strictly and the redirect uri is kept as it is`() {
        assertEquals(
            "https://app.example/cb?x=a%20b&code=c&state=ab%2Bcd%20%7Bx%7D%26",
            OAuthService.withParams("https://app.example/cb?x=a%20b", mapOf("code" to "c", "state" to "ab+cd {x}&", "none" to null)),
        )
        assertEquals("cursor://cb?code=c", OAuthService.withParams("cursor://cb", mapOf("code" to "c")))
    }

    @Test
    fun `a loopback redirect with a fragment does not match`() {
        assertTrue(OAuthService.redirectMatches("http://localhost/cb", "http://localhost:5000/cb"))
        assertFalse(OAuthService.redirectMatches("http://localhost/cb", "http://localhost:5000/cb#x"))
    }

    @Test
    fun `long text keeps its start and end`() {
        assertEquals("short", "short".cutMiddle(9))
        assertEquals("aaaaaa\n…[82 characters cut]…\nbbb", ("a".repeat(45) + "b".repeat(46)).cutMiddle(9))
    }
}
