# 0001. Split public and internal API inside one application

- Status: Proposed
- Date: 2026-12-11

## Context

Vaadin is being replaced by a separate frontend application that talks to the backend over HTTP.
Today the backend exposes one machine API (`POST /api/v1/reports`, API-key auth, stateless) and
renders the admin UI server-side through Vaadin with session/form login (`SecurityConfig`).

Once the frontend exists, the backend serves two different audiences:

- **Reporters**: SDKs and client applications that submit bug reports from anywhere on the internet.
- **Operators**: people managing projects, connections, pipelines and reports through the admin UI,
  normally from the internal network.

These audiences differ in authentication, exposure, stability guarantees and rate of change.
Relying only on a reverse proxy to hide admin endpoints of a single API makes the protection an
operational detail that is easy to get wrong.

## Decision

Keep **one deployable application** with **two separate APIs by design**:

| | Public API | Internal API |
|---|---|---|
| Path | `/api/v1/**` | `/internal/api/**` |
| Consumers | SDKs, client apps | Our own frontend only |
| Auth | Project API key (`ApiKeyFilter`), stateless | Session cookie (HttpOnly, SameSite) + CSRF token |
| Contract | Versioned, backward compatible, deprecation before removal | No version promise; evolves with the frontend |
| OpenAPI | Published group `public` | Separate group `internal`, source for the generated TS client |
| Network | Exposed by the reverse proxy | Not routed by the public proxy |

Implementation rules:

1. Each API has its own `SecurityFilterChain` with its own `securityMatcher`. The Vaadin chain is
   replaced by the internal chain once the migration ends.
2. Internal controllers live in a `controller/internal` (or `api/internal`) package per slice;
   public controllers stay in `controller/`. Controllers never serve both APIs.
3. Network separation is enforced in the app, not only in the proxy: the internal API is served on a
   second Tomcat connector (e.g. `server.port=8080` public, `8081` internal) and the internal chain
   rejects requests that did not arrive on the internal port. The public proxy only forwards 8080.
4. The frontend is served from the same origin as the internal API (through the internal proxy), so
   no CORS configuration is needed and cookies work without cross-site settings.

## Consequences

- An internal endpoint cannot be exposed by accident through a proxy misconfiguration.
- The public contract can stay small and stable while the internal one changes freely.
- One build, one database, one transaction boundary — no distributed-system cost.
- Two OpenAPI groups and two sets of controllers to maintain; some read models will exist in both.
- Local dev needs both ports (or a dev-profile flag that accepts internal requests on the main port).

## Alternatives considered

- **Single API, protected by the reverse proxy only** — simplest, but safety depends on proxy rules,
  and public and internal endpoints share one auth model and one versioning policy.
- **Two deployables (ingest service + admin service)** — real isolation, but brings a shared-database
  or inter-service problem that the current scale does not justify. Can be revisited later: the
  package split in this ADR is the seam it would cut along.
- **JWT bearer tokens for the frontend** — needed only for cross-origin or third-party clients.
  Tokens in browser storage are exposed to XSS; session cookies on the same origin are safer here.
