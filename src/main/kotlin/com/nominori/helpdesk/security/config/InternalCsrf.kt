package com.nominori.helpdesk.security.config

import org.springframework.security.web.csrf.CookieCsrfTokenRepository
import org.springframework.stereotype.Component

/**
 * CSRF token store of the internal API chain, shared with the JSON login so it can rotate the token after login.
 * Deliberately not a `CsrfTokenRepository` bean, so other filter chains keep their own default.
 */
@Component
class InternalCsrf {
    val repository: CookieCsrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse().apply { setCookiePath("/") }
}
