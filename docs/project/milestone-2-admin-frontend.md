# Milestone 2 — Admin frontend

Goal: every screen of the Vaadin UI has a working replacement in `frontend/` (React SPA, [ADR-0005](../adr/0005-frontend-stack.md)),
built to [frontend-design.md](../development/frontend-design.md), so that Vaadin can be removed in milestone 3.

Follows [milestone 1](milestone-1-frontend-preparation.md) (internal API, durable pipeline).

## Done

- [x] Scaffold: Vite + React + TS, Tailwind/shadcn with Geist tokens, Motion, TanStack Router/Query, client generated
      from the `internal` OpenAPI group (orval), i18n EN/PL/UK/RU, nginx image and compose service.
- [x] Login: ASCII bug background, lockout countdown, scatter on success (design 4.3).
- [x] App shell: top bar, tabs with sliding underline, ⌘K command menu, user menu (theme, language, sign out),
      theme and language saved to the account.
- [x] Reports list: filters/search/sort in the URL, paging, animated rows, sliding hover (design 4.2).
- [x] Board: kanban by workflow status, project filter, drag between columns with lift/tilt/settle, optimistic move
      with rollback, keyboard dragging (design 4.1).
- [x] Default error screen when the backend is unreachable.

## Pages still to build

Order is a suggestion: each item is one PR. Replaces the Vaadin view in brackets.

1. [x] **Report detail** `/reports/:id` (`ReportDetailDialog`): header with workflow status menu, description, repro
       steps, environment, collapsible stack trace, summary, pipeline timeline live over SSE
       (`/internal/api/pipeline/events`), assign / re-run / delete.
2. [x] **New issue dialog** (`NewIssueDialog`): from Reports and Board; inline validation; the new row/card animates in.
3. [x] **Projects** `/projects` (`ProjectsView`): list, create, API key shown once in a reveal-and-copy dialog.
4. [x] **Project** `/projects/:id` (`PipelineEditorView`): Pipeline tab (drag to reorder steps — second use of
       design 4.1, enable switch, step sheet with the dynamic form, "Test step"); Settings tab (rename, rotate key, delete).
5. [x] **Connections** `/connections` (`ConnectionsView`, `FieldForm`): grouped by type, dynamic form, write-only
       secrets, "Test connection" result inline.
6. [x] **Users** `/users` (`UsersView`, admin): table, create, role, enable/disable, reset password, delete.
7. [x] **Settings** `/settings` (`ProfileView`): profile, change password, theme, accent colour, language.
8. [x] **Command menu search**: jump to a report by id or title and to a project (pages and actions already work).

Shared pieces: `components/dynamic-fields.tsx` (FieldSpec forms, write-only secrets), `confirm-dialog.tsx`,
`key-reveal-dialog.tsx`, `action-result.tsx` (test results), `underline-tabs.tsx`. Admin pages use `lib/guards.ts`.

Not possible yet: renaming a project (the API has no rename endpoint).

## Backend tasks

- [ ] Stable error `code` on ProblemDetail and field errors (e.g. `connection.inUse`, `user.lastAdmin`) so the
      frontend can translate errors; it falls back to the English `detail` until then.
- [ ] Translate `FieldSpec` labels by field key on the frontend (fallback: the English label).
- [ ] Revoke a project API key without issuing a new one (left over from milestone 1).
- [ ] Project rename endpoint (`PATCH /projects/{id}`), then a rename field on the project Settings tab.
- [ ] Accept `stackTrace` in the internal create-issue request (the New issue dialog can't send one today).
- [ ] Optional: manual card order within a board column (needs a position column + move endpoint change; today
      columns are sorted newest first).

## Tooling

- [x] CI (`.github/workflows/ci.yml`): backend `./gradlew build`; frontend `typecheck`, `test` (includes the i18n key check), `build`;
      fail when the generated API client is out of date with the exported OpenAPI document.
- [ ] Contract check for the `public` OpenAPI group (left over from milestone 1).
- [ ] Split the main frontend chunk (~600 kB before gzip) with manual chunks or lazy-loaded vendor code.
- [ ] Frontend component tests with MSW for the drag/rollback and form flows.

## Open questions

- Confirm the motion reading of the two references (drag and login background) against the videos.
- Optional pages: dashboard at `/` (needs a counts endpoint), pipeline activity feed (SSE already exists).

## Done when

- Every Vaadin view listed above has a replacement reachable from the new shell, in all four languages.
- Admin-only pages and actions are hidden for non-admins and rejected by the API.
- CI runs backend and frontend checks on every push.

---

# Milestone 3 — Remove Vaadin (outline)

- [x] Delete the `*/ui` Vaadin packages, `ui/AppShell`, `palettes.css`, the Vaadin security chain and dependencies;
      remove the internal API fallback controller workaround for Vaadin's servlet.
- [x] Copy `color_scheme`/`palette` into `ui_settings` with a Flyway migration, then drop the columns (ADR-0004 note;
      `V9__Theme_into_ui_settings`, `PATCH /me/preferences` removed).
- [x] Production deployment: frontend nginx container on the internal network in front of port 8081; public API
      only on 8080 (`compose.yaml`, [deployment.md](../guide/deployment.md)); calendar versions and release workflow
      ([releasing.md](../development/releasing.md)).
- [ ] Later, separately: OIDC login (ADR-0001 follow-up); job claiming or RabbitMQ before running more than one
      backend instance (ADR-0003).
