# Live telemetry

The **Telemetry** page shows an application's logs and metrics live, while you watch. Helpdesk writes none of it
to the database: close the page and the data is gone ([ADR-0008](../adr/0008-live-only-telemetry.md)). Only
sources with [background monitoring](#background-monitoring) keep their recent logs, in memory. To measure an
application over time and create reports, see [Performance](performance.md).

## Try it

`samples/telemetry-demo` in the repository is a small Spring Boot app with an Actuator, steady traffic and
optional OTLP log export. Its README shows how to run it and add both kinds of source.

## Sources

An admin adds a source per application under **Telemetry → Add source**:

| Kind | What helpdesk reads |
|---|---|
| Spring Boot Actuator | `/actuator/prometheus`, `/actuator/logfile` and `/actuator/health` under the base URL |
| Prometheus | The metrics URL itself, e.g. `http://app:9100/metrics` (metrics only) |
| OpenTelemetry (push) | Logs the application exports to helpdesk |

Tokens are never saved on the server. Each user keeps them in the **vault** of their own browser
(**Settings → Vault**), unlocked with a passkey or a passphrase.

## Spring Boot Actuator

Expose the endpoints and, for log tailing, write a log file:

```yaml
management:
  endpoints.web.exposure.include: health,prometheus,logfile
logging:
  file.name: /var/log/app/app.log
```

Add `io.micrometer:micrometer-registry-prometheus`. Protect the endpoints, for example with a bearer token
checked by Spring Security, and make sure the helpdesk backend can reach them. On the source page, choose
**Add token**, paste the token, and press **Start**. A token without a scheme is sent as `Bearer <token>`.

The dashboard starts with presets for request rate, errors, latency, JVM memory, GC, CPU, threads, connection
pool and log events. **Add panel** picks a metric, an aggregation (value, rate, average, p50/p95/p99) and a chart.
**Restore defaults** brings the presets back.

## OpenTelemetry logs

Point the application's OTLP/HTTP log exporter at helpdesk's public port, using the project's API key:

```properties
OTEL_LOGS_EXPORTER=otlp
OTEL_EXPORTER_OTLP_LOGS_PROTOCOL=http/protobuf
OTEL_EXPORTER_OTLP_LOGS_ENDPOINT=https://helpdesk.example.com/api/v1/otlp/v1/logs
OTEL_EXPORTER_OTLP_LOGS_HEADERS=X-Api-Key=<project API key>
```

Logs reach whoever is watching a source of that project and are dropped otherwise. When it creates the source,
helpdesk shows a **viewer token** once; add it to your vault to watch. An admin can issue a new one, which
invalidates the old token.

## Background monitoring

By default Helpdesk reads an application only while someone watches it. An admin can switch a source to
**background monitoring** with the radar button on its card ([ADR-0010](../adr/0010-background-app-monitoring.md)):

- Helpdesk watches the application on its own: it tails the log file every 5 seconds and checks health every
  30 seconds. OTLP sources keep the records the application pushes, even when nobody watches.
- The most recent log lines stay in backend memory: 24 hours, at most 5,000 lines and 16 MB per source. Nothing is written to
  the database, and a restart starts empty.
- [AI agents](ai-agents.md) with the `telemetry:read` permission read these logs.
- Pulled sources need the application token here. It is stored encrypted on the server and never shown again;
  leave the field empty to keep the stored token. [Performance measuring](performance.md) uses the same token.

Watching a source in the web UI works as before, with the token from your browser vault.

Limits are set with `helpdesk.telemetry.monitor.buffer-lines`, `buffer-size`, `retention`, `log-interval`,
`log-retry-interval` (after a 404 from the log file) and `health-interval`. Pointing a source at another project,
URL or service starts its log buffer empty.
