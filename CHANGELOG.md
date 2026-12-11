# Changelog

Versions are `YYYY.M.N`: release year, month, and the number of the release within that month
(see [Releasing](https://github.com/nominori-dev/helpdesk/blob/master/docs/development/releasing.md)). Format follows [Keep a Changelog](https://keepachangelog.com/).

## [Unreleased]

### Added
- Documentation site (VitePress, `docs/`) with a public API reference generated from the OpenAPI document,
  published to GitHub Pages.

## [2026.12.2] - 2026-12-11

First published release; `2026.12.1` was tagged but never built or published.

### Fixed
- The generated API client has a fixed header, so a version bump no longer changes it and fails CI.
- `.env.example` states the minimum lengths: secret key 16 characters, admin password 10.

## [2026.12.1] - 2026-12-11

First release of the API-only backend with the separate admin frontend.

### Added
- Admin frontend (`frontend/`): Vite + React + TypeScript, Tailwind/shadcn, Motion; reports list and detail with
  a live pipeline timeline, kanban board with drag and drop, projects with a drag-to-reorder pipeline editor,
  connections, users, settings, ⌘K command menu. English, Polish, Ukrainian and Russian.
- Internal API (`/internal/api/**`, session + CSRF) on its own port for the frontend, with OpenAPI documents and a
  generated TypeScript client.
- Durable pipeline runs: stored events survive restarts, retries with backoff for transient failures, no duplicate
  issues when a run is repeated, live progress over server-sent events.
- Production Docker setup: backend and frontend images, `compose.yaml` with MySQL on a named volume,
  backup and restore scripts, health checks.
- Release version (`VERSION`) in the build, `/actuator/info`, the OpenAPI documents and the frontend user menu.

### Changed
- Theme and accent colour are stored in the user's `ui_settings` (Flyway V9 moves existing values).

### Removed
- Vaadin UI. The backend serves only the public and internal APIs; any other path answers 401/403.
- `PATCH /internal/api/me/preferences` (replaced by `PUT /internal/api/me/ui-settings`).
