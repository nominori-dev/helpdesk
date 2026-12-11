# 0002. REST + OpenAPI for the internal API

- Status: Proposed
- Date: 2026-12-11

## Context

The internal API (ADR-0001) has exactly one consumer: our admin frontend. Its domain is a handful of
resources — projects, connections, pipeline steps, reports, step executions, users — with CRUD,
list filtering/paging, and a report detail view that includes executions. Performance is not a
primary concern. springdoc-openapi is already a dependency.

GraphQL was considered for query flexibility; gRPC for typed contracts.

## Decision

Use **REST over JSON**, described by **OpenAPI**, with a **generated TypeScript client**.

Conventions:

- Resources under `/internal/api/{resource}`; plural nouns; `GET/POST/PATCH/DELETE`.
- Lists: `?page=&size=&sort=field,dir` plus resource-specific filters (e.g. `status`, `severity`,
  `projectId`, `q`); response `{ items, page, size, total }`.
- Composite read endpoints are allowed where a screen needs them (e.g. report detail with executions).
- Errors: RFC 9457 `ProblemDetail` everywhere, with field errors for Jakarta Validation failures.
- Timestamps: ISO-8601 UTC. IDs: as today (numeric), exposed as JSON numbers.
- Contract: Kotlin DTOs are the source of truth → springdoc generates the `internal` OpenAPI group →
  frontend generates its client (e.g. `openapi-typescript`/orval) in CI. A contract diff check in CI
  flags breaking changes to the **public** group.
- Live updates (pipeline progress) use Server-Sent Events, see ADR-0003.

## Consequences

- End-to-end typing from Kotlin to TypeScript with tooling already in the project.
- Standard HTTP semantics: caching, status codes, simple per-endpoint authorization with Spring Security.
- Screens that need new data shapes require a backend change; acceptable with one consumer owned by the same team.

## Alternatives considered

- **GraphQL (Spring for GraphQL)** — flexible queries, but adds per-field authorization, N+1
  handling (DataLoaders over lazy JPA relations), a second schema next to the DTOs, awkward uploads
  and weaker HTTP caching. The flexibility pays off with many heterogeneous clients, which we do not
  have. Revisit if third parties start building on the data.
- **gRPC** — browsers need grpc-web and a proxy; no benefit for an admin UI.
