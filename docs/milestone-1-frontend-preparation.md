# Milestone 1 — Backend preparation for a separate frontend

Goal: the backend exposes everything the admin UI needs through a documented internal API, pipeline
processing is durable, and Vaadin can be removed screen by screen. No frontend code in this milestone.

Decisions applied: [ADR-0001](adr/0001-split-public-and-internal-api.md),
[ADR-0002](adr/0002-rest-openapi-for-internal-api.md), [ADR-0003](adr/0003-durable-pipeline-events.md),
[ADR-0004](adr/0004-frontend-data-in-backend.md).

## Open decisions (settle before starting)

- [ ] **Migration strategy**: run Vaadin and the new frontend side by side and move screen by screen
      (recommended), or switch in one go.
- [ ] **Operator auth**: keep form login + session now, or move to OIDC (e.g. Keycloak) in this milestone.
- [ ] **Frontend stack** (after this milestone's API exists).

## Tasks

### A. API split and security (ADR-0001)
- [ ] Internal `SecurityFilterChain` for `/internal/api/**`: session cookie, CSRF (cookie token for SPA),
      JSON 401/403 instead of login redirects, login/logout endpoints, keep `LoginThrottle`.
- [ ] Second Tomcat connector for the internal port; reject internal requests on the public port
      (dev profile may allow both).
- [ ] Two springdoc groups: `public` and `internal`.
- [ ] Package convention for internal controllers; extend the module-boundary test to enforce it.

### B. API conventions (ADR-0002)
- [ ] Global `ProblemDetail` error handling incl. validation field errors.
- [ ] Shared paging DTO and query parameter handling.
- [ ] Contract check in CI for the `public` OpenAPI group (breaking-change diff).

### C. Internal endpoints (one slice per PR)
- [ ] `security`: `/me`, preferences, user management (admin).
- [ ] `project`: CRUD, API key create/rotate/revoke.
- [ ] `connection`: CRUD, test connection; secrets write-only, never returned.
- [ ] `pipeline`: steps CRUD + reorder, available action types and their config schema.
- [ ] `report`: list with filters/paging, detail with executions, status change, delete, re-run pipeline.
- [ ] `summary`: preview endpoint if the UI needs it.

### D. Durable pipeline (ADR-0003)
- [ ] Add `spring-modulith-starter-jpa`; Flyway migration for the event publication table.
- [ ] Switch `PipelineRunner` to `@ApplicationModuleListener`; remove the `@Async` path.
- [ ] Idempotent steps (skip steps already `SUCCESS` for the report, restore their URL variables).
- [ ] Retry with backoff for transient errors; final `FAILED` state; manual re-run endpoint.
- [ ] Bounded executor config; startup sweep for reports stuck in `PROCESSING`.
- [ ] SSE endpoint for report/pipeline progress.

### E. User data (ADR-0004)
- [ ] Flyway migration: `ui_settings` JSON column; copy `color_scheme`/`palette` into it.
- [ ] `/me` read/update; size limit on `ui_settings`.

## Done when
- Every Vaadin screen has the internal endpoints it needs, documented in the `internal` OpenAPI group.
- A pipeline interrupted by a restart completes after startup without duplicate external issues.
- Tests cover each new endpoint and the retry/idempotency behaviour; external HTTP is mocked.
