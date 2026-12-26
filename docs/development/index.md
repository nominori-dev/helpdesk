# Local setup

Needs JDK 21 and Node 26.

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'   # backend on :8080, H2 database in ./data
npm --prefix frontend install
npm --prefix frontend run dev                               # admin UI on http://localhost:5173
```

Sign in as `admin` with the dev password from `src/main/resources/application-dev.yaml`. In dev the internal API
is served on the main port and the Vite dev server proxies `/internal/api` to it.

## Commands

| Task | Command |
|---|---|
| Backend tests | `./gradlew test` (one class: `./gradlew test --tests '*AnonymizerTest'`) |
| Frontend checks | `npm --prefix frontend run typecheck`, `test`, `build` |
| Export the OpenAPI documents | `./gradlew test --tests '*OpenApiExportTest'` |
| Regenerate the API client | the export, then `npm --prefix frontend run api:generate` |
| Regenerate the plugin components | `./gradlew test --tests '*UiCatalogTest'`, then `npm --prefix plugin-sdk run generate` |
| Plugin SDK checks | `npm --prefix plugin-sdk run typecheck`, `test` |
| Documentation site | `npm --prefix docs run dev` ([details](documentation.md)) |

CI runs all of these on every pull request and fails when the generated API client or the exported public API
document is out of date.

## Performance measuring in development

Measuring needs a Prometheus ([guide](../guide/performance.md)). With the dev profile the internal API is on port 8080,
so use your own Prometheus with the scrape job from the guide and `host.docker.internal:8080` as the backend, and
start the backend with `HELPDESK_PROMETHEUS_URL=http://localhost:9090` and `HELPDESK_PROMETHEUS_TOKEN`.

## Layout

- `src/main/kotlin/com/nominori/helpdesk/`: one package per feature slice (`report`, `project`, `connection`,
  `pipeline`, `plugin`, `summary`, `security`, `web`), each layered `controller` → `dto` → `service` → `repository` → `model`.
- `frontend/`: the admin UI ([design spec](frontend-design.md), [ADR-0005](../adr/0005-frontend-stack.md)).
- `plugin-sdk/`: TypeScript SDK for plugins ([guide](plugins.md)). `samples/`: example plugin and telemetry source.
- `docs/`: this site. `scripts/`: release, backup and restore.
