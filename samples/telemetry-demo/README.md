# Telemetry demo

A small Spring Boot "shop" for trying helpdesk's live telemetry ([guide](../../docs/guide/telemetry.md)):

- **Actuator** on port 8095: `/actuator/prometheus`, `/actuator/logfile` and `/actuator/health`, behind
  `Authorization: Bearer demo-actuator-token` (`DEMO_ACTUATOR_TOKEN`).
- **Traffic generator**: about 8 requests/s against its own API (`DEMO_TRAFFIC_RPS`). The traffic includes slow
  outliers, 404s and occasional 500s, so every preset chart has data, Hikari pool metrics included.
- **OTLP log export** (optional): set `DEMO_OTLP_ENDPOINT` and `DEMO_OTLP_API_KEY` to send its logs to helpdesk.

## Run

Start helpdesk (backend and frontend), then:

```bash
DEMO_OTLP_ENDPOINT=http://localhost:8085/api/v1/otlp/v1/logs \
DEMO_OTLP_API_KEY=<project API key> \
../../gradlew -p samples/telemetry-demo bootRun
```

Run it from the repository root. Leave out the two `DEMO_OTLP_*` variables if you only want the Actuator source.

## Watch it in helpdesk

1. Create a project and note its API key.
2. Under **Telemetry**, add a source of kind **Spring Boot Actuator** with base URL `http://localhost:8095`.
   Open it, add the token `demo-actuator-token` to your vault, and press **Start**.
3. For [performance reports](../../docs/guide/performance.md), store the same token once with the radar button on the
   source's card and switch the source on under **Telemetry → Performance**.
4. For logs pushed over OTLP, add a source of kind **OpenTelemetry (push)** for the same project with service
   name `shop-api`. Add the viewer token it shows to your vault and press **Start**.
