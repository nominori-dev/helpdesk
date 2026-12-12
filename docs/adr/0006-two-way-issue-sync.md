# 0006. Two-way issue status sync via tracker webhooks

- Status: Proposed
- Date: 2026-12-12

## Context

Pipeline steps create GitHub/GitLab issues for reports, but nothing flows back: closing the issue leaves the report
open on the board, and resolving the report leaves the issue open. Only the issue URL was stored
(`step_execution.result_url`), so an incoming event could not be matched to its report.

## Decision

1. **Issue links.** A new `issuesync` slice stores `issue_link` rows (report, connection, provider, project,
   number/iid, URL, last known state). Pipeline handlers return an `ExternalIssueRef`, and the runner publishes
   `IssueLinkedEvent`. Flyway V11 backfills links from the stored URLs of earlier runs.
2. **Inbound: provider webhooks** on the public port, `POST /api/v1/hooks/{connectionId}`. Each request is
   authenticated by the connection's **webhook secret**, not an API key:
   - GitHub: HMAC-SHA256 of the raw body (`X-Hub-Signature-256`).
   - GitLab: the secret token (`X-Gitlab-Token`).
   - Both are compared in constant time. Failures are throttled per client address.

   Mapping:
   - GitHub "closed as completed" → RESOLVED, "closed as not planned" → CLOSED, "reopened" → OPEN.
   - GitLab close → RESOLVED, reopen → OPEN.
3. **Outbound.** Changing a report's board column publishes `ReportWorkflowChangedEvent` (durable, ADR-0003). The
   slice then opens or closes every linked issue of a connection that has status sync on.
4. **No echo loops.** Both sides compare open/closed state instead of tagging events with their origin:
   - A webhook records the issue's new state on its link before moving the report. The outbound handler skips
     links already in the wanted state.
   - Deliveries caused by our own updates find the report already in a matching column, and are ignored.
5. **Switch.** Status sync is on for a connection while its webhook secret is set. The UI can register the webhook
   through the tracker's API, generating a secret when none is set (`helpdesk.public-url` gives the URL), or turn
   sync off.

## Consequences

- The public port accepts unauthenticated-by-key requests on `/api/v1/hooks/**`; the security chain only allows
  `POST` there and the controller rejects anything without a valid secret.
- Outbound updates are best effort: a failed tracker call is logged and not retried (the next board move tries
  again). Webhooks the tracker could not deliver are retried by the tracker itself.
- Moving between OPEN and IN_PROGRESS, or between RESOLVED and CLOSED on GitLab, does not touch the issue.
- One connection can serve several repositories with one shared secret.

## Alternatives considered

- **Polling the trackers**: no public URL needed, but slow and costs API quota per linked issue.
- **GitHub App**: per-installation webhooks and fine-grained auth, but a much larger setup for self-hosters.
