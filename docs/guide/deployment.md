# Deployment

Production runs three containers, and optionally a fourth, from [compose.yaml](https://github.com/nominori-dev/helpdesk/blob/master/compose.yaml):

| Service | Image | Published | Purpose |
|---|---|---|---|
| `mysql` | `mysql:8.4` | — | database; data in the `helpdesk-mysql` volume |
| `backend` | `ghcr.io/nominori-dev/helpdesk-backend:<version>` | `8080` | public report API (`/api/v1`), plugin API (`/api/plugin/v1`) |
| `frontend` | `ghcr.io/nominori-dev/helpdesk-frontend:<version>` | `127.0.0.1:8090` | admin UI; proxies `/internal/api` to `backend:8081` |
| `prometheus` | `prom/prometheus` | — | optional: [performance measurements](performance.md); data in the `helpdesk-prometheus` volume |

The internal API (8081) is reachable only on the compose network, through the frontend. Health and build info
(8082, `/actuator/health`, `/actuator/info`) stay inside the backend container and drive its health check.

The `prometheus` service starts only when it is enabled in `.env` ([how](performance.md#enable-it)).

## Install

On a host with Docker and the Compose plugin, put `compose.yaml`, `.env.example` and `scripts/` in a directory
(or clone the repository), then:

```bash
cp .env.example .env
chmod 600 .env
openssl rand -base64 32   # use for HELPDESK_SECRET_KEY; repeat for the two database passwords
docker compose up -d
docker compose ps         # all three become "healthy" within a minute or two
```

Sign in to the admin UI with `HELPDESK_ADMIN_USER` / `HELPDESK_ADMIN_PASSWORD` and change the password in
**Settings**. The bootstrap admin is created only while no admin exists.

If the images are not published (private registry, no access), `docker compose up -d --build` builds them from the
checkout. For a private GitHub repository, sign in first: `docker login ghcr.io` with a token that can read packages.

### Network and TLS

- **Public API**: put a TLS reverse proxy (Caddy, nginx, Traefik, a load balancer) in front of port 8080 and
  forward only `/api/`. Set `HELPDESK_PUBLIC_BIND=127.0.0.1:8080` when the proxy runs on the same host.
  The backend trusts `X-Forwarded-For` / `-Proto` only from private-network addresses.
  GitHub/GitLab issue webhooks arrive there too (`/api/v1/hooks/`); set `HELPDESK_PUBLIC_URL` to the proxy's
  external address for [issue status sync](issue-sync.md).
  [Plugins](plugins.md) call `/api/plugin/` there. The backend calls plugins, so their addresses must be reachable
  from its container (`localhost` there is the container itself).
- **Admin UI**: keep it off the internet. The default `127.0.0.1:8090` needs an SSH tunnel
  (`ssh -L 8090:localhost:8090 host`); set `HELPDESK_ADMIN_BIND` to an internal or VPN interface address to share it.
  Serve it over TLS too if it leaves the host, so the session cookie is marked `Secure`.

## Backups

All state is the MySQL database plus `HELPDESK_SECRET_KEY` from `.env`. Without that key, connection secrets in a
backup cannot be decrypted, so store `.env` safely (it contains secrets) next to the dumps.

If performance measuring is enabled, its measurements are in the `helpdesk-prometheus` volume and **not** in these
dumps. Without them performance reports open empty; everything else is unaffected. To keep them, stop the `prometheus`
service and copy its volume as shown for MySQL below.

```bash
scripts/backup.sh                       # backups/helpdesk-YYYYmmdd-HHMMSS.sql.gz, keeps the newest 14 (KEEP=n)
BACKUP_DIR=/mnt/backup scripts/backup.sh
```

The dump is consistent while the application keeps running (`mysqldump --single-transaction`). Schedule it with
cron and copy `backups/` off the host:

```text
15 3 * * *  cd /opt/helpdesk && scripts/backup.sh >> backups/backup.log 2>&1
```

A file-level copy of the volume also works, with the stack stopped:

```bash
docker compose stop
docker run --rm -v helpdesk-mysql:/data -v "$PWD/backups:/backup" alpine \
  tar czf /backup/helpdesk-mysql-volume.tar.gz -C /data .
docker compose start
```

### Restore

```bash
scripts/restore.sh backups/helpdesk-20261211-031500.sql.gz
```

It stops the backend and frontend, replaces the database with the dump, and starts them again. Flyway brings an
older dump's schema up to date on start. Use the same `HELPDESK_SECRET_KEY` as the installation that made the dump.

## Upgrade

```bash
scripts/backup.sh
sed -i 's/^HELPDESK_VERSION=.*/HELPDESK_VERSION=2026.12.2/' .env   # the new release
docker compose pull && docker compose up -d
```

Take `compose.yaml` from the new release too (compare it with yours if you changed it). New settings are listed in
`.env.example`; all of them are optional. `compose.yaml` needs Docker Compose 2.23.1 or newer.

Database migrations run automatically when the backend starts. To roll back, set the previous version and restore
the backup taken before the upgrade (migrations are not reversed).

## Operations

- Logs: `docker compose logs -f backend` (rotated: 5 × 10 MB per container).
- Version: shown in the admin UI's user menu; `docker compose exec backend curl -s localhost:8082/actuator/info`.
- Pipelines left unfinished by a restart are picked up again when the backend starts.
