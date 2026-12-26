# 0008. Live-only telemetry

- Status: Proposed; partly superseded by [ADR-0010](0010-background-app-monitoring.md) (monitored sources keep recent logs in memory); [ADR-0014](0014-performance-measurements.md) adds measurements over time, in Prometheus
- Date: 2026-12-12

## Context

Operators want to watch an application's logs and key metrics from helpdesk: live logs like Vercel's, and a few
ready-made charts (Grafana without the setup). Storing telemetry would make helpdesk a log and metrics store, with
retention, anonymisation of personal data in log lines, and a much larger attack surface. The tokens that read an
application's Actuator endpoints are also too sensitive to keep in the database (ADR-0007).

## Decision

Helpdesk **shows telemetry only while someone is watching** and stores none of it.

- The database holds only configuration: the **telemetry source** (project, kind, base URL, scrape interval,
  service name) and its dashboard layout.
- **Pull sources** (Spring Boot Actuator, plain Prometheus):
  - The browser opens a live session and sends the application token from its vault. The token stays in backend
    memory for that session only.
  - While the session's SSE stream is open, a virtual thread scrapes `/actuator/prometheus` (or the Prometheus URL) at the
    source's interval, tails `/actuator/logfile` with HTTP `Range` every 2 seconds, and polls `/actuator/health`.
  - Sessions end when the stream closes, after 30 minutes, or when an unopened session is 60 seconds old. Each user
    may have 5 sessions and the instance 50.
- **Push sources** (OpenTelemetry):
  - Applications export logs over OTLP/HTTP (protobuf or JSON) to `/api/v1/otlp/v1/logs` on the public port,
    authenticated by the project's API key.
  - Logs are forwarded to live viewers of that project's sources and otherwise dropped.
  - Watching needs a **viewer token** (`hdv_…`), shown once and kept in the browser vault. The database stores
    only its SHA-256 hash. The API key alone therefore lets an application send logs, not read them.
- Charts are computed in the browser from the raw samples (counter rates, histogram quantiles). The browser keeps a
  short rolling window: 180 scrapes and 5,000 log lines.
- Spring Boot sources get a preset dashboard (requests, errors, latency, JVM memory, GC, CPU, threads, Hikari,
  log events). Panels can be added, edited and removed, and the layout is saved per source.

## Consequences

- No retention, no personal data at rest, nothing to anonymise.
- No history: what happened before the page was opened cannot be seen. Incidents still need a real
  observability stack.
- Charts restart empty on every session.
- The backend sees the application token while a session runs (ADR-0007: "not stored", not "never seen").
- Metrics and traces over OTLP are left for later; OTLP carries logs only.

## Alternatives considered

- **Short retention in the database**: still personal data at rest, plus retention jobs.
- **Embedding Grafana**: a second product to run and secure, with its own users and storage.
- **The browser scraping the application directly**: blocked by CORS, and it would expose the application's
  management port to every operator's browser.
