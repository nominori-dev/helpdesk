# Helpdesk frontend

Admin UI for the helpdesk backend. Stack and design: [ADR-0005](../docs/adr/0005-frontend-stack.md),
[frontend design spec](../docs/development/frontend-design.md).

## Develop

```bash
npm install
npm run dev          # http://localhost:5173, proxies /internal/api to the backend on :8080
```

Start the backend first (repo root): `./gradlew bootRun --args='--spring.profiles.active=dev'`.
Dev login: `admin` / `admin-change-me`.

## API client

The typed client in `src/lib/api/generated` is generated from the backend's OpenAPI document — never edit it by hand.

```bash
(cd .. && ./gradlew test --tests '*OpenApiExportTest')   # writes build/openapi/internal.json
npm run api:generate
```

## Checks

```bash
npm run typecheck
npm test             # unit tests, includes the translation completeness check
npm run build
```

## Translations

`src/i18n/locales/<lng>/<namespace>.json` for `en` (source), `pl`, `uk`, `ru`. Add every new key to all four;
`npm run i18n:check` fails otherwise. Polish, Ukrainian and Russian need `_one/_few/_many/_other` plural forms.
