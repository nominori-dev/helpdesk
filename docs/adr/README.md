# Architecture Decision Records

Short records of decisions that shape the system. One file per decision, numbered, never rewritten:
a changed decision gets a new ADR that supersedes the old one.

Status values: Proposed → Accepted → (Deprecated | Superseded by ADR-NNNN).

| ADR | Title | Status |
|---|---|---|
| [0001](0001-split-public-and-internal-api.md) | Split public and internal API inside one application | Proposed |
| [0002](0002-rest-openapi-for-internal-api.md) | REST + OpenAPI for the internal API | Proposed |
| [0003](0003-durable-pipeline-events.md) | Durable pipeline execution via persisted events, no broker yet | Proposed |
| [0004](0004-frontend-data-in-backend.md) | Frontend/user data lives in the backend database | Proposed |
| [0005](0005-frontend-stack.md) | Frontend stack: Vite SPA with React, Tailwind, shadcn/ui and Motion | Proposed |
| [0006](0006-two-way-issue-sync.md) | Two-way issue status sync via tracker webhooks | Proposed |
| [0007](0007-browser-vault.md) | Secrets for servers and applications live in a browser vault | Proposed |
| [0008](0008-live-only-telemetry.md) | Live-only telemetry | Proposed, partly superseded by ADR-0010 |
| [0009](0009-web-ssh-browser-keys.md) | Web SSH with browser-held keys | Deprecated |
| [0010](0010-background-app-monitoring.md) | Background monitoring of applications | Proposed |
| [0011](0011-mcp-agent-access.md) | AI agent access over MCP with per-user scoped tokens | Proposed |
| [0012](0012-ui-layouts.md) | UI layouts as validated data | Accepted |
| [0013](0013-plugins.md) | Plugins as external services with a component catalog | Proposed |
| [0014](0014-performance-measurements.md) | Performance measurements and reports | Proposed |

Milestone plan that applies these decisions: [milestone 1](../project/milestone-1-frontend-preparation.md).

## Template

```markdown
# NNNN. Title

- Status: Proposed
- Date: YYYY-MM-DD

## Context
## Decision
## Consequences
## Alternatives considered
```
