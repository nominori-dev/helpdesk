# 0013. Plugins as external services with a component catalog

- Status: Proposed
- Date: 2026-12-25

## Context

Teams want to connect systems Helpdesk does not know, and to see their data next to a report. Custom HTTP steps cover
one-way calls, but not own settings, new kinds of connection or anything in the UI. Extensions must not weaken what the
rest relies on: a strict CSP, anonymised data leaving the system, project access, and a UI that looks and works the
same everywhere.

## Decision

- A plugin is an **HTTP service** that someone runs next to Helpdesk. **No plugin code runs in the backend or in the
  browser.**
- It describes itself in a **manifest**: connection types, pipeline steps, UI views, events and permissions. Helpdesk
  rejects unknown fields. The admin approves exactly what was shown (a digest of the manifest); a changed manifest takes
  effect only after another approval.
- **A closed API, separate from the others**: `/api/plugin/v1`, with a token per plugin. Every operation needs a
  permission and is limited to the projects the admin chose; other projects look as if they did not exist. Texts are
  anonymised.
- **Helpdesk calls the plugin** for steps, connection tests, views and events, signed with HMAC-SHA256 over time, path
  and body. Answers have size and time limits, and redirects are not followed.
- **UI is data.** A plugin answers with a tree of components from `UiCatalog`, which is the single description: the
  backend validates every view against it, and the types of the SDK and the frontend and the reference are generated
  from it. The frontend draws the tree with the app's own components. There is no field for CSS, class names, markup or
  scripts, like in layouts (ADR-0012).
- **Four slots**: report main column, report side column, project tab, own page. The host draws title, plugin name,
  loading and failure, so a plugin cannot pass as Helpdesk or break a page. Plugin blocks come after the built-in ones.
- **Existing features stay the owners.** Plugin connections are stored encrypted like others, and plugin steps run in
  the durable pipeline (ADR-0003) with its retries, log and links. The slices define small interfaces that the plugin
  slice implements; they do not know plugins.

## Consequences

- Plugins can be written in any language and are deployed, updated and restarted without Helpdesk.
- Every view is a request to the plugin, so a slow plugin has slow blocks. It cannot slow down the page around them.
- A plugin receives the secrets of its own connections. Admins must trust whoever runs it.
- New components and slots need a change in Helpdesk. Adding is compatible; changing or removing needs a new
  `apiVersion`.
- Events survive a restart of Helpdesk, but are attempted only three times. A plugin that must not miss a report uses a
  pipeline step or reads the list of reports.

## Alternatives considered

- **JARs loaded into the backend**: full access to data and secrets, tied to internal classes, and one bad plugin takes
  the application down.
- **JavaScript in the browser** (module federation, web components): needs a weaker CSP, runs with the user's session,
  and cannot be kept consistent.
- **Sandboxed iframes**: safe, but every plugin brings its own look, themes, focus handling and sizing problems.
- **Reusing the internal API or MCP tokens**: they act as a user and change with the admin UI.
