# 0014. Performance measurements and reports

- Status: Proposed
- Date: 2026-12-26

## Context

Live telemetry (ADR-0008) shows metrics only while someone watches and needs the application token from that person's
browser vault. It cannot answer "how did the application perform during yesterday's load test?" or "is this release
slower than the last one?". Admins need measurements over time and reports they can come back to, without handling
an application token each time.

Background monitoring (ADR-0010) already lets the backend read an application on its own, with a credential stored
encrypted on the server. Performance data itself must not go into Helpdesk's database, and Helpdesk must keep working
without any of this.

## Decision

Measurements are kept in **Prometheus**, an **optional** part of the installation. It is switched on in the
environment (`HELPDESK_PROMETHEUS_URL`, `HELPDESK_PROMETHEUS_TOKEN` and the Compose profile `performance`). Without
it Helpdesk runs as before, measures nothing, and the Performance page explains how to enable it.

**Prometheus reads Helpdesk, not the applications.** An admin switches measuring on per telemetry source.

- Helpdesk lists the measured sources at `/prometheus/targets` (Prometheus HTTP service discovery) and serves the
  figures of each at `/prometheus/targets/{id}`. For every such request it reads the application with the credential
  stored for background monitoring, or with none if none is stored.
- The application token is decrypted only inside the telemetry slice (`TelemetryService.scrapeMetrics`). It is not in
  Prometheus' configuration, and no performance API or page accepts or returns one.
- These two paths need the bearer token shared with Prometheus. They answer only on the internal port, and the
  frontend's nginx does not forward them.
- Helpdesk passes on a fixed set of figures (`helpdesk_app_*`) and adds up what is not needed: latency buckets carry
  only `le`, endpoints only method and URI template. That is up to a few hundred series per source instead of
  thousands. Requests to `/actuator` are left out, because Helpdesk causes them.
- `helpdesk_app_up` is 0 for timeouts, refused connections and HTTP errors of the application. Configuration
  problems (401, 403, 404, no known metrics) are shown to the admin instead and do not count as downtime.

**Reports** are stored in the database as a title, a source and a period of at most 7 days: no figures. Opening one
calculates it from Prometheus: key figures, the same figures for the period before, up to 120 points per chart and
the slowest endpoints. In the UI it can be compared with another report of the same source.

**Access**: everything is for admins only. A user without the application token cannot read its metrics today, and
stored measurements must not become a way around that.

**Limits**: Prometheus deletes data by age and size (90 days, 10 GB by default). Helpdesk measures at most 20 sources
and keeps 100 reports per source (`helpdesk.performance.*`); more is refused with an explanation.

## Consequences

- No performance figures in Helpdesk's database or its backups. A report whose period Prometheus has deleted can no
  longer show figures. Whoever needs them longer raises the retention.
- A protected application needs its token stored once, when its source is set up under background monitoring. The
  risk described in ADR-0010 applies: database plus `helpdesk.secret-key` gives access to those endpoints.
- Prometheus has no login of its own. In `compose.yaml` it is published nowhere and shares a network only with the
  backend.
- A slow application occupies one request thread for at most 10 seconds per reading, and no database connection.
- Counts are Prometheus estimates (`increase`), exact enough for reports but not for billing.
- Figures come from one process. For several instances behind a load balancer, add one source per instance.
- Percentiles need histogram buckets, which the application must publish.
- Sources that push OTLP cannot be measured, because they send logs only.

## Alternatives considered

- **One row per source and minute in Helpdesk's database**: no second system, but it puts time series into the
  application database and its backups, and needs its own aggregation and retention.
- **Prometheus reading the applications directly**: their tokens would be in its configuration file.
- **A snapshot of the figures in each report**: survives the retention, but is performance data in the database.
- **The token from the browser vault**: needs a person with an unlocked vault for the whole measurement.
- **Applications push metrics over OTLP**: no application token at all, but every application must be reconfigured.
