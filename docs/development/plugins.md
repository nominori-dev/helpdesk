# Building plugins

A plugin is an HTTP service that Helpdesk calls ([ADR-0013](../adr/0013-plugins.md)). The TypeScript SDK in
[`plugin-sdk/`](https://github.com/nominori-dev/helpdesk/tree/master/plugin-sdk) takes care of the protocol; any other
language works with the [protocol](#protocol) below. The
[example plugin](https://github.com/nominori-dev/helpdesk/tree/master/samples/plugin-demo) uses every extension point.

## With the SDK

Needs Node 22.18 or newer. The package is not published to a registry yet: build it in a checkout (`npm install`,
`npm run build` in `plugin-sdk/`) and install it from that path.

```ts
import { HelpdeskClient, List, serve } from '@nominori/helpdesk-plugin-sdk'

const helpdesk = new HelpdeskClient({ url: process.env.HELPDESK_URL!, token: process.env.HELPDESK_PLUGIN_TOKEN! })

serve(
  {
    key: 'acme_tickets',
    name: 'Acme tickets',
    version: '1.0.0',
    permissions: ['reports:read'],
    connections: {
      account: {
        label: 'Acme account',
        fields: [{ name: 'token', label: 'Token', secret: true }],
        test: async ({ token }) => ({ success: token !== '', message: 'Signed in' }),
      },
    },
    steps: {
      create_ticket: {
        label: 'Create Acme ticket',
        connection: 'account',
        fields: [{ name: 'title', label: 'Title', default: '{{report.title}}' }],
        run: async ({ idempotencyKey, connection, config, summary }) => {
          const url = await createTicket(connection!.token!, idempotencyKey, config.title!, summary)
          return { success: true, message: 'Ticket created', url }
        },
      },
    },
    ui: {
      similar: {
        slot: 'report.sidebar',
        title: 'Latest reports',
        render: async ({ project }) => {
          const { items } = await helpdesk.reports({ projectId: project!.id, size: 5 })
          return { view: List({ items: items.map((r) => ({ title: r.title, reportId: r.id })) }) }
        },
      },
    },
  },
  { port: 8099, signingSecret: process.env.HELPDESK_SIGNING_SECRET },
)
```

`serve` listens on `127.0.0.1`; pass `host` to change that. To use another server or a serverless platform, take
`createHandler`, which turns a `Request` into a `Response`.

Start it without a secret first: it then serves only its manifest, which is all that installing needs. After
[installing](../guide/plugins.md#install) it, restart it with the two credentials.

## What a plugin can add

| Part | Limits |
|---|---|
| `connections` | 5 types. Fields marked `secret` are write-only. |
| `steps` | 10 actions, each with its own fields and one of the plugin's connections, or none. |
| `ui` | 3 views per slot: `report.main`, `report.sidebar`, `project.tab` (admins), `page`. `adminOnly` hides a view from others. |
| `events` | `report.created`, `report.status_changed`; need `reports:read`. |
| `permissions` | `projects:read`, `reports:read`, `reports:write` for the [plugin API](../reference/plugin-api.md). |

Keys (of the plugin and its parts) match `[a-z][a-z0-9_]{1,30}`. They are stored in connections and pipelines, so do not
change them later.

### Steps

- **Create things once.** A step can run again after a timeout or restart, with the same `idempotencyKey`. Look it up
  before you create anything.
- Answer `retryable: true` for temporary failures; Helpdesk tries again later.
- `url` is shown at the report, and later steps can use it as <code v-pre>{{steps.acme_tickets.create_ticket.url}}</code>.
- `test: true` means that an admin pressed *Test step*, with a sample report.

### Views

A view is built from the [components](../reference/plugin-ui.md) and nothing else: no HTML, CSS, scripts or images.
Helpdesk checks it and draws it like the rest of the UI, on any screen and in light and dark mode.

A `Button` or a `Form` calls `render` again with `action: { name, values }`. Do the work and return the new view, with
a `toast` if you like. Check `user.role` yourself when an action is not for everyone. The user's `language` is in the
call; your texts are shown as they are.

### Events

Helpdesk sends an event up to three times within a few seconds and then drops it. For something that must happen for
every report, use a step. A plugin that creates reports also gets `report.created` for those: ignore reports with the
source `PLUGIN`, or it never stops.

## Protocol

All paths are below the plugin's address. Bodies are JSON.

| Call | Body | Answer | Time limit |
|---|---|---|---|
| `GET /manifest` | — (not signed) | the manifest | 10 s |
| `POST /connections/{key}/test` | `{values}` | `{success, message}` | 30 s |
| `POST /steps/{key}` | `{idempotencyKey, test, report, summary, links, connection, config}` | `{success, message, url?, retryable?}` | 30 s |
| `POST /ui/{key}` | `{slot, user, language, report, project, action}` | `{view, toast?: {message, tone}}` | 10 s |
| `POST /events` | `{id, type, occurredAt, reportId, projectId, from, to}` | ignored | 10 s |

[`types.ts`](https://github.com/nominori-dev/helpdesk/blob/master/plugin-sdk/src/types.ts) describes every field. Answers
are at most 1 MB, the manifest 48 KB. Redirects are not followed.

```json
{
  "apiVersion": 1,
  "key": "acme_tickets",
  "name": "Acme tickets",
  "version": "1.0.0",
  "permissions": ["reports:read"],
  "connections": [{ "key": "account", "label": "Acme account", "fields": [{ "name": "token", "label": "Token", "secret": true }] }],
  "steps": [{ "key": "create_ticket", "label": "Create Acme ticket", "connection": "account" }],
  "ui": [{ "key": "similar", "slot": "report.sidebar", "title": "Latest reports" }]
}
```

### Verify the signature

Every `POST` has two headers:

- `X-Helpdesk-Timestamp`: seconds since 1970
- `X-Helpdesk-Signature`: `v1=` and the hex HMAC-SHA256 of `<timestamp>.<path>.<body>`, with the signing secret as key

The path starts after the plugin's address (`/steps/create_ticket`), and the body is the text as received. Compare in
constant time, and refuse calls older than five minutes.
