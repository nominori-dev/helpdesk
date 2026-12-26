# Changelog

Versions are `YYYY.M.N`: release year, month, and the number of the release within that month
(see [Releasing](https://github.com/nominori-dev/helpdesk/blob/master/docs/development/releasing.md)). Format follows [Keep a Changelog](https://keepachangelog.com/).

## [Unreleased]

## [2026.12.5] - 2026-12-26

### Added
- Performance measurements and reports for admins (ADR-0014, **Telemetry → Performance**): Helpdesk reads the metrics
  of selected applications every 15 seconds and shows response times, traffic, errors, CPU, memory, database
  connections and the slowest endpoints of any period up to 7 days. Periods can be saved as reports and compared.
  Admins do not enter an application token for it: the one stored for the source is used, and it never leaves the
  backend.
- Optional `prometheus` service in `compose.yaml` that keeps these measurements outside Helpdesk's database. Off by
  default; enabled with three settings in `.env` ([guide](https://github.com/nominori-dev/helpdesk/blob/master/docs/guide/performance.md)).
- Plugins (ADR-0013, **Plugins** page for admins): external services that add connection types, pipeline actions,
  blocks on the report page, project tabs and pages. An admin installs a plugin from its address after reviewing what
  it asks for, and chooses its projects.
- Plugin API (`/api/plugin/v1`): the fixed set of operations a plugin can use, limited by its permissions and projects.
  Texts are anonymised.
- Component library for plugin UI: 24 components that Helpdesk draws itself. Plugins cannot send CSS, HTML or scripts.
- TypeScript SDK (`plugin-sdk/`) and an example plugin (`samples/plugin-demo`).

### Changed
- `compose.yaml` needs Docker Compose 2.23.1 or newer.

### Fixed
- An application that stops in the middle of an answer no longer blocks its background monitor or live session: the
  answer is given up after 5 seconds.

## [2026.12.4] - 2026-12-24

### Added
- Layouts (ADR-0012, **Settings → Layout**): choose how the web UI is arranged, like a theme. Five built-in ones
  (Default, Sidebar, Triage, Kanban, Focus) and up to 12 of your own, made with a live **Customize layout** panel from
  any page: navigation, page order and start page, spacing, table or cards, board columns or rows, the blocks of a
  report and more. Pages, columns and blocks can be hidden but not removed.
- AI agents can design layouts with the new permission `layouts:write` (tools `list_layouts`, `get_layout`,
  `save_layout`, `apply_layout`). Connected agents must sign in again to get it. Layouts are validated data and cannot
  contain CSS, HTML or scripts.

### Changed
- On phones, reports are shown as cards, the navigation scrolls sideways, and the board scrolls when you swipe over
  cards (hold a card to move it).

### Security
- Changing or resetting a password revokes the user's agent tokens.
- A telemetry source moved to another project, URL or service starts with an empty log buffer.
- Application tokens can no longer appear in monitoring errors or the server log; tokens with characters that are
  not allowed in a header are rejected.
- Log buffers of monitored sources are limited to 16 MB (`helpdesk.telemetry.monitor.buffer-size`) as well as 5,000
  lines, and OTLP attributes are limited in number and length.
- Agent sign-in requests are rate limited per client, and many pending ones no longer block new sign-ins.
- Updated Spring Boot to 4.1.4 and Kotlin to 2.4.21.

### Fixed
- Agent sign-in: works when the web UI is on a non-standard port, keeps `state` and redirect URIs unchanged, and
  survives a revoked or expired grant. `HELPDESK_MCP_BASE_URL` now reaches the backend in `compose.yaml`.
- Using an agent token while it is being refreshed no longer signs the agent out.
- `get_report` works for reports with long stack traces: long fields are cut, and the summary, which repeats them,
  is left out.
- `get_app_logs` with `minLevel` keeps stack traces and recognises level names such as `Warning` and `Critical`.
- Background monitoring: resumes reading the log file after a 404, stops when the project is deleted, and no longer
  repeats lines after the source is saved.
- MCP: JSON-RPC batches are answered for protocol versions that have them.

## [2026.12.3] - 2026-12-13

### Added
- Documentation site (VitePress, `docs/`) with a public API reference generated from the OpenAPI document,
  published to GitHub Pages.
- Two-way issue status sync with GitHub and GitLab (ADR-0006): closing or reopening an issue moves its report on
  the board, and moving the report closes or reopens the issue. Webhooks arrive on the public port at
  `/api/v1/hooks/{connectionId}`, authenticated by the connection's new **Webhook secret**. Set
  `HELPDESK_PUBLIC_URL` to register them from the connection editor. Existing issues are linked on upgrade.
- Browser vault (ADR-0007, **Settings → Vault**): tokens and keys for your own servers are kept encrypted in the
  browser, unlocked with a passkey or a passphrase, and never sent to the database. The admin frontend now sends a
  strict Content-Security-Policy.
- Live telemetry (ADR-0008): live logs, health and preset metric dashboards for Spring Boot Actuator and Prometheus
  sources, and OpenTelemetry log export to `/api/v1/otlp/v1/logs`. Nothing is stored; data flows only while
  someone watches.
- AI agents over MCP (ADR-0011): Helpdesk is an MCP server at `/mcp` on the web UI's address. Agents such as
  Claude Code sign in through the browser (OAuth 2.1 with PKCE and dynamic client registration) or use a personal
  token. Each agent acts as its user, limited to the permissions (`reports:read`, `reports:write`,
  `telemetry:read`) and projects chosen on the consent page; **Settings → AI agents** lists and revokes access.
  Reports created by agents show the source **AI agent** with the agent's name on the board and report page.
  Reverse proxies must pass `/mcp`, `/oauth/` and `/.well-known/oauth-*` to the frontend.
- Background monitoring of telemetry sources (ADR-0010): monitored applications are watched by the backend
  without a viewer, and their recent logs (24 hours, 5,000 lines) are kept in memory for agents. Pulled sources
  store their application token encrypted for this.
- Web SSH for admins (ADR-0009), **deprecated and disabled by default** pending an in-depth security review. The
  code ships but stays off: the backend creates no SSH endpoints unless `helpdesk.ssh.enabled=true`, and the
  **SSH** page appears only in a frontend built with `VITE_SSH_ENABLED=true`. When enabled: xterm.js terminals to
  configured hosts, keys kept in the browser vault that sign the login in the browser, host keys trusted on first
  use, and sessions logged without their content.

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
