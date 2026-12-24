# AI agents (MCP)

Helpdesk is a [Model Context Protocol](https://modelcontextprotocol.io) server. AI agents such as Claude Code can
search and read bug reports, move them on the board, read recent logs of monitored applications and design the
[layout](layouts.md) of your web UI
([ADR-0011](../adr/0011-mcp-agent-access.md)).

An agent acts **as you**: never with more permissions than your role, and only with the scopes and projects you
grant. You can see and revoke every agent's access in **Settings → AI agents**.

## Connect Claude Code

Use the address of your helpdesk web UI with `/mcp` appended:

```bash
claude mcp add --transport http helpdesk https://helpdesk.example.com/mcp
```

Then run `/mcp` in Claude Code and pick **helpdesk**. Your browser opens Helpdesk (sign in if needed) and asks what
the agent may do:

- **Permissions**: untick what the agent does not need.
- **Projects**: all projects, or only some.

After **Allow**, the browser returns to Claude Code. The sign-in lasts 30 days from its last use; Claude Code
refreshes it on its own.

## Other clients

Any client that speaks MCP over streamable HTTP works with the same URL. Clients that support MCP authorization
(Cursor, VS Code, Codex, MCP Inspector …) sign in through the browser like Claude Code.

For clients without browser sign-in, or for scripts and CI, create a **personal token** in **Settings → AI
agents → New personal token**. Choose its permissions, projects and expiry. Copy it when shown: Helpdesk keeps only
a hash. Send it as a header:

```bash
claude mcp add --transport http helpdesk https://helpdesk.example.com/mcp \
  --header "Authorization: Bearer hdp_…"
```

As JSON, for clients configured with a file:

```json
{
  "mcpServers": {
    "helpdesk": {
      "type": "http",
      "url": "https://helpdesk.example.com/mcp",
      "headers": { "Authorization": "Bearer hdp_…" }
    }
  }
}
```

## Permissions

| Scope | Allows | Tools |
|---|---|---|
| `reports:read` | Read bug reports and projects | `list_projects`, `search_reports`, `get_report` |
| `reports:write` | Create reports, move them between board columns | `create_report`, `set_report_status` |
| `telemetry:read` | Read logs and health of monitored applications | `list_projects`, `list_apps`, `get_app_logs` |
| `layouts:write` | Design and switch the [layout](layouts.md) of your web UI | `list_layouts`, `get_layout`, `save_layout`, `apply_layout` |

Reports an agent creates show **AI agent** as their source, with the agent's name and its user, e.g.
*Claude Code (alice)*, on the board and on the report page. Moving a report to *Resolved* or *Closed* also closes
its linked GitHub/GitLab issues when [issue status sync](issue-sync.md) is on.

`get_app_logs` answers in plain text, one log line per row (`<time> <LEVEL> <text>`). An answer is cut at about
40,000 characters and lines at 2,000; the first row says how many lines matched and how many are shown. Agents
narrow with `minLevel`, `since` and `contains`. `get_report` cuts very long fields, such as stack traces, in the
middle.

Logs are available only for applications with **background monitoring** on (see
[Live telemetry](telemetry.md#background-monitoring)).

## Deployment

- Agents must reach the web UI's address. The admin frontend proxies `/mcp`, `/oauth/` and
  `/.well-known/oauth-*` to the backend's internal port; a reverse proxy in front must pass them too.
- The OAuth metadata uses the address of the request. Behind proxies that change the host or scheme, set
  `HELPDESK_MCP_BASE_URL` to the web UI's external address, e.g. `https://helpdesk.example.com`.
- Revoking a token, disabling a user or removing a scope from their role takes effect on the agent's next call.
- Changing or resetting a user's password revokes all their agent tokens; agents must sign in again.
