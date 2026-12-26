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

    /** Read by an optional Prometheus next to the backend (ADR-0014); not forwarded by the frontend's nginx. */
    const val PROMETHEUS_PREFIX = "/prometheus"

    /** Plugin API (ADR-0013): below the public prefix, but for installed plugins with their own token. */
    const val PLUGIN_PREFIX = "$PUBLIC_PREFIX/plugin"

    /**
     * Agent endpoints (ADR-0011: MCP and its OAuth server). Users reach them where they reach the admin frontend,
     * so they are served with the internal API, never on the public port.
     */
    fun isAgentPath(path: String) =
        path == "/mcp" || path.startsWith("/mcp/") || path.startsWith("/oauth/") || path.startsWith("/.well-known/oauth-")

    /** Paths answered only on the internal port when it is separate. */
    fun isInternal(path: String) = path.startsWith(PREFIX) || isAgentPath(path) ||
        path == PROMETHEUS_PREFIX || path.startsWith("$PROMETHEUS_PREFIX/")
}
