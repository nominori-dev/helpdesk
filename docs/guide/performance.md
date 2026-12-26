# Performance

Admins can let Helpdesk measure how applications perform over time and turn any period into a **report**: response
times, traffic, errors, CPU, memory, database connections and the slowest endpoints, compared with the period before
or with another report ([ADR-0014](../adr/0014-performance-measurements.md)).

The measurements are kept in **Prometheus**, never in Helpdesk's database. Prometheus is optional: without it
everything else works, and **Telemetry → Performance** says that measuring is not set up.

## Enable it

Needs Docker Compose 2.23.1 or newer. Set these in `.env`:

```properties
COMPOSE_PROFILES=performance
HELPDESK_PROMETHEUS_URL=http://prometheus:9090
HELPDESK_PROMETHEUS_TOKEN=<random string, e.g. from openssl rand -hex 24>
```

```bash
docker compose up -d
```

This starts a fourth container, `prometheus`. It is not published on any port, because it has no login of its own.

| Setting | Default | Meaning |
|---|---|---|
| `HELPDESK_PROMETHEUS_RETENTION` | `90d` | How long measurements are kept |
| `HELPDESK_PROMETHEUS_MAX_SIZE` | `10GB` | Most disk space used; the oldest data goes first |
| `HELPDESK_PROMETHEUS_VOLUME` | `helpdesk-prometheus` | Docker volume with the data |

To switch it off again, remove the three settings, then:

```bash
docker compose --profile performance rm -sf prometheus
docker compose up -d
```

The data stays in its volume.

## Prepare the application

A [telemetry source](telemetry.md) of kind **Spring Boot Actuator** is needed, or **Prometheus** with the metrics
URL of an application that uses Micrometer. Other Prometheus endpoints have none of the metrics Helpdesk measures, and
OpenTelemetry sources send only logs.

Expose the metrics, and publish a latency histogram. Without it reports have averages but no percentiles:

```yaml
management:
  endpoints.web.exposure.include: health,prometheus
  metrics.distribution.percentiles-histogram.http.server.requests: true
```

The backend container must be able to reach the application. From inside it, `localhost` is the container itself:

- **Application on another host**: use its internal address.
- **Application on the Docker host**: use `http://host.docker.internal:<port>`. On Linux, add this to a
  `compose.override.yaml` next to `compose.yaml`:

  ```yaml
  services:
    backend:
      extra_hosts: ["host.docker.internal:host-gateway"]
  ```

- **Application in another Compose project**: join its network in `compose.override.yaml`, keeping Helpdesk's own:

  ```yaml
  services:
    backend:
      networks: [data, app, performance, shop]
  networks:
    shop:
      name: shop_default
      external: true
  ```

If the metrics are protected, the application's token must be stored **once** for the source: the radar button on its
card under **Telemetry → Sources**. The background monitoring switch there can stay off. Nobody has to enter the
token for measuring or for reports. Helpdesk keeps it encrypted, and neither the browser nor Prometheus gets it.

## Measure and create a report

1. Under **Telemetry → Performance**, switch the application on. The first reading arrives within about 30 seconds.
   Then Helpdesk reads the application every 15 seconds, whether or not anybody watches.
2. Open the application and choose a period of up to 7 days. For a load test, choose **Custom** and enter its start
   and end.
3. **Create report** saves the period under a title. Find it again under **Reports**, and choose what to compare it
   with at the top right, for example the report of the previous release.

A report stores its title and period, not the figures. It can be opened for as long as Prometheus keeps the
measurements; for older ones it says that none are left.

**Needs attention** lists what crossed one of these limits:

| Limit | |
|---|---|
| Availability | below 99 % |
| Server errors | more than 1 % of requests |
| 95th percentile (or average) response time | above 1 s, or 20 % slower than the comparison |
| CPU, average | above 80 % |
| Heap, average | above 85 % of its limit |
| Garbage collection | more than 5 % of the time |
| Waiting for a database connection | at any time |
| Restarts | any |

## How to read the figures

- **Availability** counts readings that timed out (after 5 to 10 seconds), were refused or got an HTTP error. A
  rejected token or a wrong address is shown on the Performance page and does not count as downtime.
- **Measured in N of M minutes** appears when part of the period was not measured, because measuring was off or
  Helpdesk or Prometheus was not running.
- Request counts are estimated from readings 15 seconds apart. They can differ slightly from the application's own.
- Requests to `/actuator` are left out: most are Helpdesk's own.
- With several instances behind a load balancer, add one source per instance.

## Troubleshooting

| Message | What to do |
|---|---|
| *Prometheus does not answer* | `docker compose ps prometheus`, `docker compose logs prometheus` |
| *Prometheus has stopped reading this application* | `HELPDESK_PROMETHEUS_TOKEN` differs between the containers: run `docker compose up -d` again |
| *The application refuses the access stored for this source* | Store a valid token with the radar button |
| *The application cannot be reached* | Check the address from inside the container: `docker compose exec backend curl -sv <address>` |
| *The stored access cannot be decrypted* | `HELPDESK_SECRET_KEY` has changed: store the token again |

## Use your own Prometheus

Leave out `COMPOSE_PROFILES`, point `HELPDESK_PROMETHEUS_URL` at it and add this scrape job. It must reach the
backend's internal port 8081, which must never be published to the internet.

```yaml
scrape_configs:
  - job_name: helpdesk
    scrape_interval: 15s
    scrape_timeout: 14s
    authorization:
      credentials: <HELPDESK_PROMETHEUS_TOKEN>
    http_sd_configs:
      - url: http://<backend>:8081/prometheus/targets
        refresh_interval: 15s
        authorization:
          credentials: <HELPDESK_PROMETHEUS_TOKEN>
```

Keep the interval at 15 seconds: the figures of a minute need several readings.
