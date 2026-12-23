# 0010. Background monitoring of applications

- Status: Proposed
- Date: 2026-12-13
- Partly supersedes: [ADR-0008](0008-live-only-telemetry.md) (telemetry only while someone watches)

## Context

ADR-0008 made telemetry live-only: nothing is collected unless a person has the page open, and application tokens
exist only in the browser vault. Two needs do not fit that:

- AI agents (ADR-0011) should be able to read an application's recent logs at any time, without a person watching.
- Planned features will analyse each application on their own (for example reports created automatically from
  error bursts). They need the backend to watch applications continuously.

## Decision

A telemetry source can be **monitored**. An admin switches this per source.

- The backend runs **one monitor per monitored source**:
  - Pulled sources (Actuator, Prometheus) get their own virtual thread. It tails `/actuator/logfile` every
    5 seconds and checks `/actuator/health` (or that the Prometheus URL answers) every 30 seconds, whether or not
    anybody watches.
  - OTLP push sources need no thread: records the project's applications push are kept by the monitor as they
    arrive, instead of being dropped when nobody watches.
- Each monitor keeps the **recent log lines in memory**: at most 5,000 lines, 16 MB and 24 hours per source
  (`helpdesk.telemetry.monitor.*`). Nothing is written to the database; a restart starts empty. Metrics are not
  kept.
- A pulled source needs a credential for this: the `Authorization` value for the application. It is **stored in
  the database encrypted** with `helpdesk.secret-key` (AES-GCM, `SecretCipher`), like connection secrets. It is
  never returned by the API. The UI shows only whether one is stored.
- Viewing in the web UI stays as in ADR-0008: live sessions with the token from the browser vault. Monitoring does
  not change who can watch, or how.
- Agents read monitored logs through MCP (`list_apps`, `get_app_logs`) with the `telemetry:read` scope.

## Consequences

- Recent logs are available to agents and later to automatic analysis, even when nobody had the page open.
- Log lines, which may contain personal data, now sit in backend memory for up to 24 hours for monitored
  sources. They never reach the database or backups, but a heap dump would contain them. Monitoring is off by
  default and enabled per source.
- For monitored pulled sources, the application token is in the database (encrypted). An attacker with both the
  database and `helpdesk.secret-key` can read those applications' Actuator endpoints. ADR-0007 still holds for
  every source that is not monitored.
- Monitors run on one instance. With several backend instances each would monitor every source; that is fine for
  the single-node deployment we have and must be revisited with clustering.
- The monitor is where per-application analysis plugs in later.
