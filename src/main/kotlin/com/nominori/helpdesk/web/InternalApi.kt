package com.nominori.helpdesk.web

/**
 * Path prefixes of the two HTTP APIs (ADR-0001).
 *
 * - Public API ([PUBLIC_PREFIX]): SDKs and client apps, project API key, versioned and stable.
 * - Internal API ([PREFIX]): our own admin frontend only, session cookie + CSRF, no version promise.
 *
 * Internal controllers live in `<slice>/controller/internal` and map under [PREFIX] only;
 * `ControllerPathConventionTest` enforces this.
 */
object InternalApi {
    const val PREFIX = "/internal/api"
    const val PUBLIC_PREFIX = "/api"
}
