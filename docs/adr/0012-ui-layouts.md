# 0012. UI layouts as validated data

- Status: Accepted
- Date: 2026-12-24

## Context

Users want to arrange the web UI for their work, and to let their AI agent do it for them. Free-form customization
(CSS, HTML, scripts, a grid of arbitrary widgets) breaks on small screens and with every change of the UI, and content
written by an agent or copied from elsewhere must never run in a signed-in session.

## Decision

- A layout is a **`LayoutSpec`**: choices from closed lists (enums) and orders of known items. There is no field for
  CSS, class names, markup, URLs or scripts. The name and description are plain text.
- The **components own the arrangements**. The frontend maps each choice to a responsive arrangement it already has. A
  layout says "filters at the side"; the component decides from which width there is room for it. Phones get
  one-column arrangements in every layout.
- **Nothing can be removed.** Orders always hold every item (missing ones are appended), hiding is a separate list, at
  least one item stays visible, and every hidden item has a visible way to show it. Roles decide which pages exist;
  a layout never gives access to one.
- `LayoutCatalog` is the single description of all fields. It validates, completes partial specs, reads specs saved by
  other versions leniently, and generates the JSON Schema for agents.
- Built-in layouts are code (`BuiltInLayouts`) and cannot be changed. `DEFAULT` is the arrangement from before layouts.
- **Storage** follows themes (ADR-0004): `ui_settings` of the user, keys `layout` (selected id) and `layouts` (up to 12
  of their own). Unlike the other keys, the backend owns these two: `PUT /internal/api/me/ui-settings` ignores and
  keeps them, and they change only through `/internal/api/layouts` or MCP. Otherwise a browser that saves an old copy
  of the settings would undo what an agent just saved. Changes lock the user's row.
- **MCP** (ADR-0011): scope `layouts:write` with `list_layouts`, `get_layout`, `save_layout` (a partial spec merged
  over a base) and `apply_layout`. Agents cannot delete layouts, and switch the UI only with an explicit `apply`.

## Consequences

- An agent, or a stolen token with this scope, can at worst rearrange one user's UI, which that user can undo.
- New options need code: a field in `LayoutSpec`, its entry in `LayoutCatalog`, and an arrangement in the frontend.
- Open pages poll every 15 seconds for changed layouts while visible.

## Alternatives considered

- **Custom CSS or HTML, sanitized**: responsive behaviour cannot be guaranteed, and CSS alone can hide or fake
  controls and leak data.
- **A free grid of widgets**: flexible on one screen size, but needs a design per breakpoint.
- **A table for layouts**: no query needs one; it would add a migration and a second place for preferences.
