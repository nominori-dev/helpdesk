# Live telemetry

The **Telemetry** page shows an application's logs and metrics live, while you watch. Helpdesk stores none of
it: close the page and the data is gone ([ADR-0008](../adr/0008-live-only-telemetry.md)).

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
