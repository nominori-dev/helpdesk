package com.nominori.helpdesk.web

import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class InternalPortFilterTest {
    private fun run(filter: InternalPortFilter, uri: String, localPort: Int): Pair<MockHttpServletResponse, MockFilterChain> {
        val req = MockHttpServletRequest("GET", uri).apply { this.localPort = localPort }
        val res = MockHttpServletResponse()
        val chain = MockFilterChain()
        filter.doFilter(req, res, chain)
        return res to chain
    }

    @Test
    fun `internal api is hidden on the public port`() {
        val (res, chain) = run(InternalPortFilter(8081), "/internal/api/projects", 8080)
        assertEquals(404, res.status)
        assertNull(chain.request)
        assertNull(run(InternalPortFilter(8081), "/prometheus/targets", 8080).second.request)
    }

    @Test
    fun `internal api passes on the internal port`() {
        val (_, chain) = run(InternalPortFilter(8081), "/internal/api/projects", 8081)
        assertNotNull(chain.request)
    }

    @Test
    fun `public api and disabled port setting are not filtered`() {
        assertNotNull(run(InternalPortFilter(8081), "/api/v1/reports", 8080).second.request)
        assertNotNull(run(InternalPortFilter(0), "/internal/api/projects", 8080).second.request)
    }
}
