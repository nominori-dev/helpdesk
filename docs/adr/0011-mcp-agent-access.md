# 0011. AI agent access over MCP with per-user scoped tokens

- Status: Proposed
- Date: 2026-12-13

## Context

Users want AI agents (Claude Code first, also Cursor, VS Code, Codex and others) to work with helpdesk: search
and read bug reports, move them on the board, and read recent logs of their applications. An agent must never get
more than the person who connected it, and people should choose what each agent may do and in which projects,
as popular apps do for third-party access.

## Decision

Helpdesk is an **MCP server** with its own **OAuth 2.1 authorization server**.

- **Endpoint**: `POST /mcp`, Model Context Protocol over **Streamable HTTP**, **stateless**: each request carries
  one JSON-RPC message and gets one JSON response; no sessions, no server-sent stream (`GET` answers 405).
  Protocol versions 2025-11-25, 2025-06-18, 2025-03-26 and 2024-11-05. Implemented directly (JSON-RPC over Spring
  MVC, about 150 lines) rather than with an SDK, so it works with Jackson 3 and Spring Boot 4 today.
- **Where**: on the internal port, next to the internal API, and behind the admin frontend's proxy. Agents use the
  same origin as the web UI (`https://helpdesk.example.com/mcp`). The public API port does not serve it.
- **Tools**: `list_projects`, `search_reports`, `get_report`, `create_report`, `set_report_status`, `list_apps`,
  `get_app_logs`. Tool annotations mark which are read-only.
- **Results** are sent once, as a text block: JSON, or plain log lines for `get_app_logs`. No
  `structuredContent` copy, because clients count both against the model's context (Claude Code warns above about
  25,000 tokens). Log answers are cut to about 40,000 characters and any result over 80,000 is refused with a hint
  to narrow the query.
- Reports created by an agent get the source `AGENT` and record the agent's name and user
  (`created_by_agent`, e.g. "Claude Code (alice)").
- **Scopes**: `reports:read`, `reports:write`, `telemetry:read`, and `layouts:write` (ADR-0012). A token also has a **project list** (or all
  projects). Every call checks, at that moment:
  1. the token is valid and not expired;
  2. its user exists and is enabled;
  3. the scope is in the token **and** the user's role allows it (`AgentScope.roles`);
  4. the report or application belongs to one of the token's projects (otherwise it is "not found").
  Tools the token cannot use are left out of `tools/list`.
- **Two ways to get a token**, both listed and revocable in **Settings → AI agents**:
  - **Browser sign-in** (OAuth 2.1, for clients that support MCP authorization):
    - `401` with `WWW-Authenticate: Bearer resource_metadata=…` (RFC 9728);
    - authorization server metadata (RFC 8414);
    - dynamic client registration (RFC 7591), public clients only, redirect URIs on loopback http, https or
      private-use schemes;
    - authorization code with **PKCE S256 required**; the consent page in the web UI lets the user narrow scopes
      and projects;
    - access tokens last 1 hour; refresh tokens 30 days and **rotate**; reusing an old refresh token revokes the
      grant;
    - revocation (RFC 7009).
  - **Personal tokens** created in the web UI, for clients without browser sign-in: optional expiry, sent as
    `Authorization: Bearer hdp_…`.
- Tokens are random 256-bit values stored as **SHA-256 hashes**. Pending sign-ins (10 minutes) and authorization
  codes (60 seconds, single use) live in memory only.
- Agent endpoints use their own stateless security chain: no session cookie, no CSRF. The consent step runs in the
  web UI with the user's session and CSRF protection.

## Consequences

- Claude Code connects with `claude mcp add --transport http helpdesk https://…/mcp`, then `/mcp` signs in through
  the browser. Clients without OAuth send a personal token in a header.
- A stolen token gives at most its scopes in its projects, never more than its user, and dies when the user is
  disabled or the token is revoked. A stolen refresh token used twice kills the grant.
- Agents can create reports and move them; moving to Resolved or Closed closes linked GitHub/GitLab issues
  (ADR-0006). Clients ask before using tools not marked read-only, but users should grant `reports:write` only
  where wanted.
- Pending sign-ins and codes are per instance and lost on restart (the user simply signs in again).
- No server-to-client streaming yet: long-running tools or notifications would need sessions and SSE.
