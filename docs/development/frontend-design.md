# Frontend design spec

Stack: [ADR-0005](../adr/0005-frontend-stack.md). API: `internal` OpenAPI group (ADR-0001/0002).

## 1. Principles

- **Vercel-style UI and UX** (Geist design language): monochrome, high contrast, generous whitespace, 1px hairline
  borders, small radii, minimal colour (colour only for status and the user's accent), dense but calm data views.
- **Never a visible reload.** All navigation is client-side; data loads into skeletons in place; mutations are
  optimistic where safe and roll back with a toast on failure.
- **Everything that changes, moves.** State changes animate (layout, presence, numbers), but short and physical:
  no animation blocks input, nothing longer than ~300 ms except the login background.
- **Keyboard first.** ⌘K command menu, shortcuts for common actions, visible focus rings.
- **`prefers-reduced-motion`** disables decorative motion (login background, page slides) and keeps only opacity fades.

## 2. Visual language (Vercel / Geist)

- Fonts: Geist Sans for UI, Geist Mono for ids, timestamps, API keys, stack traces.
- Colour: gray scale tokens `gray-100…1000` for both themes, background pure white / near-black.
  Status colours: blue (processing), green (success), amber (warning/retrying), red (failed), gray (skipped/new).
  The user's `palette` preference only tints focus rings, primary buttons and selection.
- Surfaces: page background, cards with 1px border and no or very soft shadow; elevated layers (menus, dialogs,
  dragged items) get a shadow.
- Components: shadcn restyled to Geist: small (32 px) controls, pill status badges with a dot, tabs with a sliding
  underline, breadcrumbs with project switcher, empty states with one-line explanation + primary action.
- Toasts (sonner) bottom-right, stacked; confirmations in dialogs for destructive actions, typing the name for
  irreversible ones (delete project).

## 3. App shell

- Top bar (Vercel dashboard style): logo · breadcrumb (`Helpdesk / Project ▾ / Page`) · ⌘K search · user menu
  (avatar initials, theme, language, sign out).
- Second row: page tabs (`Reports`, `Board`, `Projects`, `Connections`, `Users` — admin tabs hidden for USER) with
  an animated underline (`layoutId`) that slides between tabs.
- Content area max-width ~1200 px, centred; detail pages full width of the content area.

### 3.1 Layouts

Users can rearrange the shell and pages ([ADR-0012](../adr/0012-ui-layouts.md)); the above is the `DEFAULT` layout.
Rules for components:

- Read the layout with `useLayoutSpec()` and map its enums to class names in code. Never put a value from a layout into
  a class name, style or URL.
- Use container queries where a sidebar changes the room a component has (reports table, report page). Not around
  drag-and-drop areas: a container can become the reference for the fixed drag overlay.
- Below 640 px every option falls back to one column.
- Whatever can be hidden needs a visible way back (`HiddenItems`, the *More* menu, the board's counters).

### 3.2 Plugins

[Plugins](plugins.md) add blocks, tabs and pages ([ADR-0013](../adr/0013-plugins.md)) as data that `PluginView` draws:

- The host owns the frame: title, name of the plugin, loading, failure and retry. A plugin fills only the inside.
- A new component goes into `UiCatalog.kt` first; then regenerate the types and add it to
  `features/plugins/components.tsx`, built from the same parts as the rest of the UI. It has choices with meaning
  (`tone`, `variant`), never colours, sizes or class names.
- Every component must work in the narrow side column of a report and on a phone.

## 4. Motion spec

Defaults (tunable in one `motion.ts` file):

| Use | Motion |
|---|---|
| UI state changes (hover, toggles, badges) | 150 ms ease-out, or spring `{stiffness: 500, damping: 40}` |
| Layout changes (rows inserted/removed/resorted, filters applied) | `layout` + spring `{stiffness: 400, damping: 35}`; new items fade/slide 4 px in, removed items collapse height |
| Page transitions | outgoing fades out 120 ms, incoming fades + rises 8 px over 200 ms; tab underline and selected-row → detail title use shared `layoutId` |
| Dialogs / sheets / menus | scale 0.96 → 1 + fade, 180 ms; sheets slide from the right with a spring |
| Numbers (counts, totals) | animated digit roll on change |
| Live pipeline status | status dot pulses while processing; step rows morph state (icon cross-fade, colour transition); timeline grows with `layout` |

### 4.1 Drag and drop (reference: keshav, "dragging events on a calendar")

Applies to: kanban cards, pipeline step list, and any other reorderable list. Built with dnd-kit for input and
collision, Motion for rendering.

- **Pick up:** the item lifts: scale 1.02, shadow appears, fill inverts to the high-contrast surface
  (gray-1000 background, white text in light theme), cursor `grabbing`. 120 ms spring.
- **While dragging:** the item follows the pointer 1:1 (no lag), with a slight tilt proportional to horizontal
  velocity (max ±3°). Other items reflow out of the way with springs (layout animation), never jump.
  The drop target (column / gap) shows a soft placeholder with the item's height.
- **Drop:** item springs into its slot (`{stiffness: 600, damping: 45}`), shadow and fill fade back over 150 ms.
  Cancel (Esc / drop outside) springs back to origin.
- **Commit:** the move is optimistic; on API failure it animates back and shows a toast.
- Keyboard dragging (dnd-kit keyboard sensor) uses the same animations.

### 4.2 Tables (reports list, users, projects, connections)

Not reorderable, but fluent: sorting/filtering/paging animate rows with `layout` (rows slide to new positions,
incoming fade in), the loading state keeps the old rows dimmed instead of blanking, row hover highlights with a
sliding background (`layoutId` on the hover layer). Selecting a row animates into the detail page.

### 4.3 Login background (reference: stacked, ASCII shark animation)

- Full-screen canvas behind a centred login card. Light, monochrome, character/dither rendering:
  creatures are drawn into an offscreen buffer and re-rendered as a grid of glyphs / pixel blocks whose density
  follows brightness, giving the "ASCII swarm" look.
- Our motif: **bugs** (beetles/flies — it is a bug tracker) instead of sharks, slowly swimming/crawling around the
  card on smooth curved paths, occasionally passing behind it. Radial vignette fades them out near the edges and
  under the card so the form stays readable.
- Subtle reaction to the cursor (bugs steer away from the pointer). On successful login the swarm disperses
  outward while the card morphs into the app shell.
- Canvas 2D at device-pixel ratio, capped at 60 fps, paused when the tab is hidden, static frame under
  `prefers-reduced-motion`. Dark theme: light glyphs on near-black.

## 5. Pages

| Route | Page | Notes |
|---|---|---|
| `/login` | Login | Animated background (4.3); card with username, password, language picker; lockout message with countdown |
| `/reports` | Reports | Filter bar (search, project, status, workflow status, severity) synced to URL; paged table (4.2); "New issue" button |
| `/reports/:id` | Report detail | Header (title, severity, project, workflow status menu); description, repro steps, environment, stack trace (mono, collapsible), summary; live pipeline timeline (SSE); actions: assign, re-run, delete |
| `/board` | Board | Kanban by workflow status, project filter, drag between columns (4.1) |
| dialog | New issue | From Reports/Board; validates inline; new row/card animates in |
| `/projects` | Projects | Cards or table; create; API key shown once in a reveal-and-copy dialog |
| `/projects/:id` | Project | Tabs: **Pipeline** (step list, drag to reorder 4.1, enable switch, step sheet with dynamic form + "Test step"), **Settings** (rename, rotate key, delete) |
| `/connections` | Connections | Grouped by type; sheet with dynamic form, write-only secrets ("••••• set"), "Test connection" result inline |
| `/plugins` | Plugins (admin) | Install from an address after a review of permissions; switch, projects, update, credentials, remove; last failure |
| `/plugin/:plugin/:page` | Page of a plugin | In the *More* menu and ⌘K |
| `/users` | Users (admin) | Table; create, role, enable, reset password, delete |
| `/settings` | Settings | Profile, password, theme (system/light/dark), accent, language |
| ⌘K | Command menu | Jump to page, report by id/title, project; actions (new issue, toggle theme, switch layout or language) |
| panel | Customize layout | Live preview beside the page (lower half on phones); options of the open page, navigation, look |

## 6. Internationalisation

- Languages: **EN (default), PL, UA, RU**. Locale codes: `en`, `pl`, `uk` (Ukrainian), `ru`.
- i18next with JSON resources per language and namespace (`common`, `auth`, `reports`, `board`, `projects`,
  `connections`, `users`, `settings`) in `frontend/src/locales/<lng>/`. EN is the source; missing keys fall back to EN;
  a CI check fails on keys missing in any language.
- Plurals via i18next's `Intl.PluralRules` suffixes (`_one`, `_few`, `_many`, `_other`) — required for PL/UA/RU.
- Dates, relative times ("3 minutes ago") and numbers via `Intl` with the active locale.
- Enum values from the API (severity, statuses, step/connection types) are translated on the frontend by value;
  the API keeps sending enum names.
- Language choice: user setting (stored in `ui_settings.language`, ADR-0004) → browser language → `en`.
  On the login page: browser language, with a picker. Switching language is instant (no reload) and cross-fades text.
- Backend messages: ProblemDetail `detail` and field-error messages are English. To translate them, the backend adds
  a stable `code` (e.g. `connection.inUse`, `user.lastAdmin`, `validation.notBlank`) to problems and field errors;
  the frontend maps codes to translations and falls back to `detail`. (Backend task, see open items.)
- Dynamic form labels from `FieldSpec` are English today; same approach: translate by field key, fall back to label.

## 7. Open items

- Backend: error `code` on ProblemDetail and field errors; `language` documented as a `ui_settings` key.
- Confirm the reading of the two motion references (sections 4.1 and 4.3) — they were reviewed from still frames.
- Optional pages not planned yet: dashboard (`/`), pipeline activity feed.
