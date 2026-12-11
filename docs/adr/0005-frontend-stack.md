# 0005. Frontend stack: Vite SPA with React, Tailwind, shadcn/ui and Motion

- Status: Proposed
- Date: 2026-12-11

## Context

The Vaadin UI is replaced by a separate frontend that talks only to the internal API (ADR-0001, ADR-0002):
session cookie + CSRF, OpenAPI-described REST, SSE for pipeline progress. It is a login-only admin tool —
no SEO, no public pages. The UI must feel fluid: no visible page reloads, animated transitions between
pages and component states, physical-feeling drag and drop. It must support EN, PL, UA and RU (EN default).

## Decision

A static single-page app built with **Vite**, living in `frontend/` in this repository.

| Concern | Choice |
|---|---|
| Language / framework | TypeScript (strict), React 19 |
| Build | Vite; output is static files |
| Styling | Tailwind CSS v4, design tokens as CSS variables (light + dark) |
| Components | shadcn/ui (Radix primitives, code copied into the repo and restyled) |
| Animation | Motion (`motion/react`): layout animations, `AnimatePresence`, springs |
| Routing | TanStack Router (typed routes, search params as state) |
| Server state | TanStack Query; SSE events invalidate/patch cached queries |
| API client | Generated from the `internal` OpenAPI group with orval (types + Query hooks) |
| Forms | react-hook-form + zod; dynamic forms rendered from the API's `FieldSpec`s |
| Drag and drop | dnd-kit, rendered through Motion for lift/reflow/settle animations |
| Tables | TanStack Table (headless) on shadcn table markup |
| Toasts / command menu | sonner, cmdk (both shadcn-integrated) |
| i18n | i18next + react-i18next, `Intl` for dates/numbers/plurals |
| Fonts | Geist Sans / Geist Mono (self-hosted) |
| Tests | Vitest + Testing Library, MSW (mocks from OpenAPI), Playwright for end-to-end |

Serving: in production a small static web server (nginx or Caddy) on the internal network serves the files and
proxies `/internal/api` to the backend's internal port (8081), so the browser sees one origin (no CORS, cookies
work). In development the Vite dev server proxies `/internal/api` to `localhost:8080`.

## Consequences

- No Node runtime in production; the frontend deploys and rolls back independently of the backend.
- API changes break the frontend build (generated client), not the running app.
- shadcn components are our code: restyling to the design spec is expected, upgrades are manual.
- Motion adds ~30–40 kB gzipped; acceptable for an internal tool.

## Alternatives considered

- **Next.js** — server rendering, middleware and server actions are not needed for a login-only tool; would add a
  Node server and a second place where auth is handled. Static export loses dynamic routes.
- **Mantine** — faster to a complete admin UI, but harder to bend to the Vercel-like visual language than shadcn.
- **Vue 3 / Angular** — viable; React chosen for ecosystem (dnd-kit, Motion, TanStack, shadcn).
