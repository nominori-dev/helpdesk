# Helpdesk

Collects bug reports from your apps, routes them by project, and runs a per-project pipeline
(GitHub issue, GitLab issue, custom HTTP request) with an **anonymised markdown summary**.

## Run (dev)

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'
```

Open http://localhost:8080 and log in as `admin` / `admin-change-me` (dev defaults; change them).
Dev uses a file H2 database in `./data`.

## First steps
1. **Projects** → *New project* → copy the API key (shown once). Use *Rotate key* on **Default** to get its key.
2. **Projects → Pipeline** → add steps (GitHub / GitLab / Custom HTTP). Use **Test** to verify a step (sends a real request).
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
- In the UI, open a report and *Attach & run pipeline* to triage Default reports.

## Custom HTTP templates
`{{report.title}} {{report.description}} {{report.severity}} {{report.app_version}} {{report.os}}
{{report.stack_trace}} {{report.repro_steps}} {{report.project}} {{summary}} {{steps.github.url}} {{steps.gitlab.url}}`
Values are anonymised and JSON-escaped automatically.

## Production
Set: `HELPDESK_DB_URL` (e.g. `jdbc:mysql://host:3306/helpdesk`), `HELPDESK_DB_USER`, `HELPDESK_DB_PASSWORD`,
`HELPDESK_SECRET_KEY` (random, 16+ chars; encrypts stored tokens — losing it makes stored secrets unusable),
`HELPDESK_ADMIN_USER` / `HELPDESK_ADMIN_PASSWORD` (first start only). Run with `--spring.profiles.active=prod`.
Put it behind HTTPS (reverse proxy).

## Security notes
Passwords: Spring delegating encoder (BCrypt). API keys: stored as SHA-256 hashes. Step secrets: AES-256-GCM.
Anonymiser is rule-based (emails, IPs, tokens, user paths, credentials-in-text) — review summaries for your own data patterns.
