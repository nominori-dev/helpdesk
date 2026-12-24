# 0004. Frontend/user data lives in the backend database

- Status: Proposed
- Date: 2026-12-11

## Context

With a separate frontend, some data exists mainly for the UI: profile details, color scheme and
accent palette (today on `AppUser`, migration V5, enums tied to Vaadin Lumo), and future UI settings.
The question is whether this belongs in the monolith's API and database, or in a separate store owned
by the frontend.

## Decision

Store user and UI preference data **in the backend, in the same database**, as part of the user
account in the `security` slice. No separate frontend database.

- `GET /internal/api/me` — profile, roles and preferences in one call at app start.
- `PATCH /internal/api/me` / `PATCH /internal/api/me/preferences` — partial updates.
- **Typed columns** for settings the backend uses or must validate (e.g. locale, timezone, future
  notification settings).
- **One JSON column `ui_settings`** for keys owned purely by the frontend (theme, palette, list
  defaults). The backend stores it opaquely with a size limit; adding a UI setting needs no migration.
  `color_scheme` and `palette` move into it once Vaadin is removed (Flyway migration copies values).
- Exception: the `layout` and `layouts` keys are validated and changed by the backend only (ADR-0012).
- **Purely local view state** (column widths, collapsed sidebar) stays in browser `localStorage`
  and never reaches the backend.

## Consequences

- One source of truth, one backup, one auth model; preferences follow the user across browsers.
- Only one or two extra endpoints; no per-page preference calls.
- The backend does not validate `ui_settings` contents — the frontend must handle missing/unknown keys.

## Alternatives considered

- **Separate frontend database** — only makes sense with a dedicated backend-for-frontend service.
  Without one, the browser cannot reach a database, so it would mean a second service and a second
  consistency boundary for a few rows per user.
- **localStorage only** — preferences lost per browser/device; acceptable only for view state.
- **Typed column per setting** — strong validation, but a migration and DTO change for every UI tweak.

## Implementation note

Milestone 1 adds the nullable `ui_settings` column (Flyway `V6__ui_settings.sql`, JSON object stored as text,
16 KB limit) and `GET /internal/api/me`, `PATCH /internal/api/me/preferences` and `PUT /internal/api/me/ui-settings`.
`color_scheme` and `palette` stay typed columns for now because Vaadin and the new frontend run side by side
and Vaadin still reads them; they move into `ui_settings` (copied by a Flyway migration) when Vaadin is removed.

Update (Vaadin removed): `V9__Theme_into_ui_settings` copied the non-default values into `ui_settings` as
`theme` (system/light/dark) and `palette`, then dropped both columns; `PATCH /internal/api/me/preferences` is gone.
