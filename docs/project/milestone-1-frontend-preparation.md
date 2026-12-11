# Milestone 1 — Backend preparation for a separate frontend

Goal: the backend exposes everything the admin UI needs through a documented internal API, pipeline
processing is durable, and Vaadin can be removed screen by screen. No frontend code in this milestone.

Decisions applied: [ADR-0001](../adr/0001-split-public-and-internal-api.md),
[ADR-0002](../adr/0002-rest-openapi-for-internal-api.md), [ADR-0003](../adr/0003-durable-pipeline-events.md),
[ADR-0004](../adr/0004-frontend-data-in-backend.md).

## Open decisions (settle before starting)

- [x] **Migration strategy**: Vaadin and the new frontend run side by side; screens move one at a time.
- [x] **Operator auth**: session login (JSON `POST /internal/api/auth/login`) for now; OIDC later.
- [x] **Frontend stack**: see [ADR-0005](../adr/0005-frontend-stack.md) and [frontend-design.md](../development/frontend-design.md).

## Tasks

### A. API split and security (ADR-0001)
- [x] Internal `SecurityFilterChain` for `/internal/api/**`: session cookie, CSRF (cookie token for SPA),
      JSON 401/403 instead of login redirects, login/logout endpoints, keep `LoginThrottle`.
- [x] Second Tomcat connector for the internal port; reject internal requests on the public port
      (dev profile may allow both).
- [x] Two springdoc groups: `public` and `internal`.
- [x] Package convention for internal controllers; extend the module-boundary test to enforce it.

### B. API conventions (ADR-0002)
- [x] Global `ProblemDetail` error handling incl. validation field errors.
- [x] Shared paging DTO and query parameter handling.
- [ ] Contract check in CI for the `public` OpenAPI group (breaking-change diff) — CI exists now; check still open.

### C. Internal endpoints (one slice per PR)
- [x] `security`: `/me`, preferences, user management (admin).
- [x] `project`: CRUD, API key create/rotate. (Revoke without issuing a new key: not done.)
- [x] `connection`: CRUD, test connection; secrets write-only, never returned.
- [x] `pipeline`: steps CRUD + reorder, available action types and their config schema.
- [x] `report`: list with filters/paging, detail with executions, status change, delete, re-run pipeline.
- [x] `summary`: no endpoint needed; the summary is part of report detail.

### D. Durable pipeline (ADR-0003)
- [x] Add `spring-modulith-starter-jpa`; Flyway migration for the event publication table.
- [x] Switch `PipelineRunner` to `@ApplicationModuleListener`; remove the `@Async` path.
- [x] Idempotent steps (skip steps already `SUCCESS` for the report, restore their URL variables).
- [x] Retry with backoff for transient errors; final `FAILED` state; manual re-run endpoint.
- [x] Bounded executor config; startup sweep for reports stuck in `PROCESSING`.
- [x] SSE endpoint for report/pipeline progress.

### E. User data (ADR-0004)
- [x] Flyway migration: `ui_settings` JSON column (V6).
- [x] Copy `color_scheme`/`palette` into `ui_settings` — done after the Vaadin removal (`V9__Theme_into_ui_settings`).
- [x] `/me` read/update; size limit on `ui_settings`.

## Done when
- Every Vaadin screen has the internal endpoints it needs, documented in the `internal` OpenAPI group.
- A pipeline interrupted by a restart completes after startup without duplicate external issues.
- Tests cover each new endpoint and the retry/idempotency behaviour; external HTTP is mocked.

## Next

Continued in [milestone 2 — admin frontend](milestone-2-admin-frontend.md).
