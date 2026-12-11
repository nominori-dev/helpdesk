# Helpdesk

Bug-report collector: POST /api/v1/reports -> route by project -> run pipeline (GitHub/GitLab/custom HTTP).
Backend: Kotlin 2.3, Spring Boot 4.1, JPA, Gradle KTS, JDK 21. DB: H2 (dev), MySQL (prod). API only, no server-side UI.
Admin frontend: `frontend/` (Vite + React + TS, Tailwind/shadcn, Motion, TanStack Router/Query; docs/adr/0005).

## Commands
- Run (dev): `./gradlew bootRun --args='--spring.profiles.active=dev'`, then `npm --prefix frontend run dev` (proxies to :8080)
- Test all: `./gradlew test`   Single: `./gradlew test --tests '*AnonymizerTest'`
- Build: `./gradlew build -x test`   Frontend: `npm --prefix frontend run typecheck|test|build`
- API client: `./gradlew test --tests '*OpenApiExportTest'` then `npm --prefix frontend run api:generate`

## Layout (src/main/kotlin/com/nominori/helpdesk)
report/ project/ connection/ summary/ pipeline/ security/ web/(shared HTTP API infra) — one package per feature slice.
Each slice is layered: `controller/` → `dto/` → `service/` (interface + `*Impl`) → `repository/` → `model/` (entities).
Controllers only call service interfaces and only return DTOs (enums are fine), never repositories or entities.
Slices avoid cycles via events (`ProjectDeletingEvent`, `ReportDeletingEvent`, `ConnectionDeletingEvent`).
Two HTTP APIs (docs/adr/0001): public `/api/v1/**` (API key) and internal `/internal/api/**` (session + CSRF, for the
admin frontend). Internal controllers go in `<slice>/controller/internal/`, map under `InternalApi.PREFIX`, return DTOs
or `PageDto`; errors are ProblemDetail via `web/ApiExceptionHandler` (NoSuchElement→404, require→400, check→409).
Admin-only endpoints use `@PreAuthorize("hasRole('ADMIN')")`. Tests log in with `web/InternalApiTestClient` (test sources).
Credentials live in `connection/` (encrypted); pipeline steps reference a connection by id.
Per-user theme/accent live in `security` prefs (`/internal/api/me`); the frontend renders them (`frontend/src/lib/theme.tsx`).
Frontend: features in `frontend/src/features/<area>/`, routes in `src/routes/`, generated client in `src/lib/api/generated`
(never hand-edit), strings in `src/i18n/locales/{en,pl,uk,ru}` (every key in all four).

## Conventions
- Constructor injection, no field `@Autowired`. allOpen is configured for JPA entities; use `val` ids with defaults.
- DTOs separate from entities. Validate input with Jakarta Validation at the controller.
- New pipeline action = implement `ActionHandler` + register by type; no changes to PipelineRunner.
- Never log secrets, API keys, tokens, or raw report bodies. Secrets encrypted at rest.
- DB schema changes only via Flyway migrations in `db/migration`.
- Tests: add/adjust a test with every behaviour change; mock external HTTP, never call real GitHub/GitLab.

## Git
- Commit messages follow Conventional Commits: `type(scope): imperative summary` (≤72 chars), e.g. `feat(pipeline): add GitLab action`.
  Types: feat, fix, refactor, perf, test, docs, build, ci, chore. Scope = package (report, project, pipeline, summary, security, web) or `ui` for `frontend/`.
- Body (optional) explains why, wrapped at 100 cols. Breaking change: `!` after type/scope + `BREAKING CHANGE:` footer.
- One logical change per commit; never commit secrets, `data/`, `node_modules/` or `frontend/dist/`.

## Working rules (token economy)
- Read only files you need; Grep/Glob before reading; read line ranges for big files.
- Don't re-read files you just edited. Pipe long output through `head`/`tail`.
- Prefer `./gradlew test --tests <X>` while iterating; run the full suite once before finishing.
- Plan first for changes touching >3 files. Keep answers short; no recap of diffs.
- `/clear` between unrelated tasks, `/compact` at ~60% context. Delegate broad searches to subagents.
- Ignore: `build/`, `.gradle/`, `node_modules/`, `frontend/dist/`, `frontend/src/routeTree.gen.ts`.
