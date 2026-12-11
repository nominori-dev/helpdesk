# Helpdesk

Collects bug reports from your apps, routes them by project, and runs a per-project pipeline
(GitHub issue, GitLab issue, custom HTTP request) with an **anonymised markdown summary**.

- **Backend** (repository root): Kotlin, Spring Boot, MySQL. API only: the public report API (`/api/v1`, API keys)
  and the internal API for the admin UI (`/internal/api`, own port). Decisions: [docs/adr](docs/adr/README.md).
- **Admin frontend** ([frontend/](frontend/README.md)): React SPA served by nginx next to the backend.

Current version: see [VERSION](VERSION) and the [changelog](CHANGELOG.md).

## Run in production

Docker Compose runs MySQL, the backend and the admin frontend; data lives in a Docker volume.

```bash
cp .env.example .env    # fill in passwords and the secret key
docker compose up -d
```

Full guide, backups and upgrades: [docs/deployment.md](docs/deployment.md).

## Develop

Needs JDK 21 and Node 26.

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'   # backend on :8080, H2 database in ./data
npm --prefix frontend install
npm --prefix frontend run dev                               # admin UI on http://localhost:5173
```

Sign in as `admin` with the dev password from `src/main/resources/application-dev.yaml`.

| Task | Command |
|---|---|
| Backend tests | `./gradlew test` (one class: `./gradlew test --tests '*AnonymizerTest'`) |
| Frontend checks | `npm --prefix frontend run typecheck`, `test`, `build` |
| Regenerate the API client | `./gradlew test --tests '*OpenApiExportTest'` then `npm --prefix frontend run api:generate` |
| Release | [docs/releasing.md](docs/releasing.md) |

## First steps
1. **Projects** → *New project* → copy the API key (shown once). Rotate the **Default** project's key to get one for it.
2. **Connections** → add GitHub / GitLab / custom HTTP credentials, then **Projects → Pipeline** → add steps.
   *Test* sends a real request.
3. Send a report:

```bash
curl -X POST http://localhost:8080/api/v1/reports \
  -H 'Content-Type: application/json' -H 'X-Api-Key: hd_...' \
  -d '{"projectName":"MyApp","title":"Crash on save","severity":"HIGH","appVersion":"1.4.2",
       "os":"macOS 15","stackTrace":"...","reproSteps":"1. ...","metadata":{"locale":"en-US"}}'
```

## Routing
- A project's key delivers to that project if `projectName` matches it; otherwise the report goes to **Default** (status `MANUAL`).
- The Default project's key may deliver to any existing project by name.
- In the admin UI, open a report and move it to a project to run that project's pipeline.

## Custom HTTP templates
`{{report.title}} {{report.description}} {{report.severity}} {{report.app_version}} {{report.os}}
{{report.stack_trace}} {{report.repro_steps}} {{report.project}} {{summary}} {{steps.github.url}} {{steps.gitlab.url}}`
Values are anonymised and JSON-escaped automatically.

## Security notes
Passwords: Spring delegating encoder (BCrypt). API keys: stored as SHA-256 hashes. Connection secrets: AES-256-GCM.
Anonymiser is rule-based (emails, IPs, tokens, user paths, credentials-in-text) — review summaries for your own data patterns.
