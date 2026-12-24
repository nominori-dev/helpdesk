# Layouts

A layout decides how the web UI is arranged: where the navigation is, which pages and columns come first, whether
reports are a table or cards. Like the theme, it is saved to your account and used on every device you sign in on. It
changes only what you see, never what you may do ([ADR-0012](../adr/0012-ui-layouts.md)).

## Pick one

Choose a layout in **Settings → Layout**, in the user menu under **Layout**, or with <kbd>⌘K</kbd>.

| Layout | For |
|---|---|
| **Default** | Tabs on top and a centred page |
| **Sidebar** | Navigation at the side and a wide page |
| **Triage** | As many reports on screen as possible, with filters beside them |
| **Kanban** | Starts on a full-width board with short cards |
| **Focus** | Roomy and quiet: only reports and the board, one column to read |

![Triage layout: an icon rail, filters beside a dense table of reports](../assets/layouts/triage-reports.webp)

![Kanban layout: a full-width board with short cards](../assets/layouts/kanban-board.webp)

![Focus layout: statuses as rows, with other pages in the More menu](../assets/layouts/focus-board.webp)

## Make your own

Open **Customize layout** with the button next to your avatar, from the user menu, with <kbd>⌘K</kbd> or in Settings.
The panel stays open while you move between pages, and every change shows at once:

- **This page**: options of the page you are on.
- **Navigation**: position, labels, order, visible pages and the start page.
- **Look**: page width, spacing and corners.

Drag an item by its handle to move it, or focus the handle and use <kbd>Space</kbd> and the arrow keys. The eye hides
an item. Nothing is saved until you press **Save**; changes to a built-in layout are saved as a new one. You can keep
12 layouts of your own.

| Page | What you can arrange |
|---|---|
| Reports | Table or cards, filters above or beside, columns and their order |
| Report | Side column left, right or below; order and column of every block |
| Board | Columns or rows, order of statuses, details on the cards |
| Projects, Telemetry | Grid or list; chart size on an application's dashboard |
| Settings | Order of the sections |

## Hidden is not gone

Nothing can be removed, only hidden, and there is always a way to show it:

- Hidden pages are in the **More** menu of the navigation, in <kbd>⌘K</kbd> and at their usual address.
- Hidden statuses on the board become a counter that opens them.
- Hidden blocks and settings are behind **Show hidden**.

## Phones and small screens

Layouts choose between arrangements that Helpdesk provides, so each of them works on every screen. On a phone the
navigation is always a row of tabs, reports are always cards, and columns stack. Side filters and sidebars appear only
where there is room for them.

## Ask your AI agent

An agent connected over [MCP](ai-agents.md) with the `layouts:write` permission can design a layout for you:

> Design me a Helpdesk layout for night shifts on a wide screen: most severe first, sidebar on the left, and hide what
> I don't need.

It saves the layout to your account, and switches to it if you asked for that. Open pages follow within about 15
seconds. The layout shows the agent's name in Settings, where you can switch back, rename or delete it.

![A layout made by an agent: labelled sidebar, filters beside the list, severity as the first column](../assets/layouts/night-reports.webp)

Agents connected before this version need to sign in again to get the new permission.
