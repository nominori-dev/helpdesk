package com.nominori.helpdesk.web

import jakarta.servlet.http.Cookie
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpSession
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import tools.jackson.databind.json.JsonMapper
import java.util.concurrent.atomic.AtomicInteger

/**
 * Logs in to the internal API the way the frontend does (CSRF cookie + X-XSRF-TOKEN header + session cookie).
 *
 * Do not use Spring's `csrf()` request post-processor for internal API requests: it swaps the chain's cookie token
 * repository for a session-based test one, which breaks the SPA CSRF setup for every later test in the context.
 */
class InternalApiTestClient(private val mvc: MockMvc, private val json: JsonMapper = JsonMapper()) {

    /** An authenticated browser session. Apply it to any request with [MockHttpServletRequestBuilder.with]. */
    data class Auth(val session: MockHttpSession, val csrfToken: String) {
        fun apply(b: MockHttpServletRequestBuilder): MockHttpServletRequestBuilder =
            b.session(session).cookie(Cookie("XSRF-TOKEN", csrfToken)).header("X-XSRF-TOKEN", csrfToken)
    }

    /** Logs in; each call uses its own client address so login throttling never interferes between tests. */
    fun login(username: String = "admin", password: String = "test-password-123"): Auth {
        val addr = "10.250.${seq.get() / 250}.${seq.incrementAndGet() % 250}"
        val anon = csrf(null)
        val login = mvc.perform(
            post("${InternalApi.PREFIX}/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(mapOf("username" to username, "password" to password)))
                .cookie(Cookie("XSRF-TOKEN", anon)).header("X-XSRF-TOKEN", anon)
                .with { it.remoteAddr = addr; it }
        ).andReturn()
        check(login.response.status == 200) { "login as $username failed: ${login.response.status} ${login.response.contentAsString}" }
        val session = login.request.getSession(false) as MockHttpSession
        // the token is rotated on login; fetch the new one for this session
        return Auth(session, csrf(session))
    }

    private fun csrf(session: MockHttpSession?): String {
        val res = mvc.perform(get("${InternalApi.PREFIX}/auth/csrf").apply { if (session != null) session(session) })
            .andReturn().response
        return json.readTree(res.contentAsString).path("token").asString()
    }

    fun perform(auth: Auth, request: MockHttpServletRequestBuilder): ResultActions = mvc.perform(auth.apply(request))

    private companion object {
        val seq = AtomicInteger()
    }
}
