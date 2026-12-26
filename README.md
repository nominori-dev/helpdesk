# Helpdesk

[![CI](https://github.com/nominori-dev/helpdesk/actions/workflows/ci.yml/badge.svg)](https://github.com/nominori-dev/helpdesk/actions/workflows/ci.yml)

Collects bug reports from your apps, routes them by project, and runs a per-project pipeline
(GitHub issue, GitLab issue, custom HTTP request) with an **anonymised markdown summary**.

![Board with bug reports grouped by status](docs/assets/board.png)

<details>
<summary>Report list</summary>

![List of bug reports with severity and status](docs/assets/reports.png)

</details>

- **Backend** (repository root): Kotlin, Spring Boot, MySQL. API only: the public report API (`/api/v1`, API keys)
  the plugin API (`/api/plugin/v1`) and the internal API for the admin UI (`/internal/api`, own port). Decisions: [docs/adr](docs/adr/README.md).
- **Admin frontend** ([frontend/](frontend/README.md)): React SPA served by nginx next to the backend.
- **Plugins** ([plugin-sdk/](plugin-sdk/README.md)): external services that add connections, pipeline actions and UI.

Current version: see [VERSION](VERSION) and the [changelog](CHANGELOG.md).

## Run in production

Docker Compose runs MySQL, the backend and the admin frontend; data lives in a Docker volume.

```bash
cp .env.example .env    # fill in passwords and the secret key
docker compose up -d
```

Full guide, backups and upgrades: [docs/guide/deployment.md](docs/guide/deployment.md).

## Develop

Needs JDK 21 and Node 26.

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'   # backend on :8080
npm --prefix frontend install && npm --prefix frontend run dev   # admin UI on http://localhost:5173
```

## Documentation

The full documentation is a VitePress site built from [docs/](docs/): `npm --prefix docs install`, then
`npm --prefix docs run dev`. Start with:

- [Introduction and first steps](docs/guide/index.md)
- [Sending reports](docs/guide/sending-reports.md) and the [public API](docs/reference/public-api.json) (OpenAPI; rendered on the site)
- [Deployment, backups, upgrades](docs/guide/deployment.md)
- [Plugins](docs/guide/plugins.md) and [building them](docs/development/plugins.md)
- [Local setup](docs/development/index.md) and [releasing](docs/development/releasing.md)
- [Architecture decisions](docs/adr/README.md)
