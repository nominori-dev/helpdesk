# 0003. Durable pipeline execution via persisted events, no broker yet

- Status: Proposed
- Date: 2026-12-11

## Context

After a report is stored, `PipelineRunner` runs the project's pipeline (GitHub/GitLab/HTTP actions).
It is triggered by `@Async @TransactionalEventListener(AFTER_COMMIT)` on `ReportAttachedEvent`, i.e.
an in-memory thread pool. Consequences today:

- A restart or crash while a job is queued or running loses it; the report stays in `PROCESSING`.
- No retry/backoff for transient failures of external systems.
- No bound on concurrency, no visibility of pending work.

RabbitMQ was proposed to make processing event-driven. The application is a single monolith with one
database, and already uses Spring Modulith (`spring-modulith-api`, BOM 2.2.0) for module boundaries.

## Decision

Make pipeline processing **durable and retryable using Spring Modulith's event publication registry
(JPA)**, not an external broker for now.

1. Add `spring-modulith-starter-jpa`. Events published inside the report transaction are stored in
   the same transaction (transactional outbox); listeners use `@ApplicationModuleListener`.
   Incomplete publications are re-submitted on startup and can be listed/retried.
   The registry table is created by a Flyway migration (no auto-DDL).
2. Pipeline steps become **idempotent**: a step that already has a `SUCCESS` execution for the report
   is skipped on re-run, so retries never create duplicate issues. Its stored URL is put back into the
   template variables for later steps.
3. Per-step **retry with exponential backoff** for transient errors (network, 5xx, 429); permanent
   errors (4xx, config) fail fast. After the final attempt the report ends in `FAILED` and the
   operator can re-run it from the UI.
4. Bounded executor (configured pool and queue size) for pipeline work.
5. A stale-job sweep on startup moves reports stuck in `PROCESSING` back to re-processing.
6. Progress is pushed to the frontend via Server-Sent Events on the internal API.

Introducing a broker later is a transport change, not a redesign: `spring-modulith-events-amqp` +
`@Externalized` publishes the same events to RabbitMQ.

## Consequences

- No lost jobs, retries, and an operator-visible failure state, without new infrastructure.
- The outbox and business data commit atomically — no dual-write between DB and broker.
- Throughput is limited to what one database and the app's instances can process; fine at current scale.
- With several app instances, listeners must coordinate (registry resubmission only on one node, or
  move to a broker / `SELECT … FOR UPDATE SKIP LOCKED` job claiming).

## When to revisit (introduce RabbitMQ)

- Running more than one instance that should share pipeline work, or
- other services need to consume report/pipeline events, or
- ingest bursts need buffering beyond what the DB-backed queue handles.

## Alternatives considered

- **RabbitMQ now** — durable and scalable, but adds infrastructure, monitoring and the DB/broker
  dual-write problem (which then needs an outbox anyway).
- **JobRunr / db-scheduler** — solid DB-backed job queues; viable, but a second mechanism next to the
  Modulith events we already structure the code around.
- **Keep `@Async`** — not acceptable for production: work is lost on restart.

## Implementation notes

- `PipelineRunner` listens with `@ApplicationModuleListener(propagation = NOT_SUPPORTED)` to
  `ReportAttachedEvent` and `PipelineRunRequestedEvent` (operator re-run, startup sweep). The run has no
  surrounding transaction on purpose: each step execution commits on its own, so progress is visible and a crash
  keeps the record of steps that already succeeded (which idempotency relies on). The registry still records and
  completes the publication. Runs of the same report are serialised in-process.
- Registry table: Flyway `V7__event_publication.sql`, based on Modulith's MySQL schema, but with `id BINARY(16)`
  because the JPA registry's UUID id is mapped by Hibernate as `binary(16)` on MySQL.
- Retry: `ActionResult.retryable` marks transient failures (network/timeout, 5xx, 429); the runner retries with
  exponential backoff (`helpdesk.pipeline.retry.*`). Pipeline handlers no longer use `HttpSupport.run`'s built-in retry.
- Bounded executor: `helpdesk.pipeline.executor.*`; a rejected run stays incomplete in the registry until restart.
- Startup sweep re-queues NEW/PROCESSING reports without an incomplete publication (needs
  `spring-modulith-events-core` on the compile classpath for `EventPublicationRegistry`).
- SSE: `GET /internal/api/pipeline/events[?reportId=]`, events named `pipeline` with `PipelineProgressDto`.
- Single instance only: per-report locking and SSE fan-out are in-memory; see Consequences for multi-instance.
