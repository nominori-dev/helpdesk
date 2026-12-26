# Plugins

A plugin is a service, run by you or someone else, that adds to Helpdesk:

| Addition | Where you find it |
|---|---|
| Kinds of connection | **Connections**, next to GitHub and GitLab |
| Pipeline actions | **Projects → Pipeline → Add step** |
| Blocks on a report | The report's page, after the built-in blocks |
| Project tabs | **Projects** → a project |
| Pages | The **More** menu and <kbd>⌘K</kbd> |

Everything a plugin adds shows the plugin's name. To write one, see [Building plugins](https://github.com/nominori-dev/helpdesk/blob/master/docs/development/plugins.md).

## Install

Only admins can install plugins.

1. Start the plugin. Its address must be reachable from the backend.
2. Open **Plugins → Install plugin** and enter the address.
3. Check what it asks for and what it adds, choose its projects, and press **Approve and install**.
4. Copy the **signing secret** and the **API token** into the plugin's settings. They are shown once; make new ones
   later with **New credentials** in the plugin's menu.

Use `https` when the plugin is on another host: reports and connection secrets travel over this connection.

## What a plugin can see

- Its own connections, with their secrets, when it runs a step or tests a connection.
- Reports that a pipeline sends it. With the permission to read reports, also all others in the projects you chose.
  Personal data in texts is replaced, as in summaries.
- Who opens one of its views, in which language, and for which report or project.

It never gets passwords, API keys, other connections or your session. It cannot run code in Helpdesk or in your
browser: it only chooses from components that Helpdesk draws. Still, install only plugins you trust: you cannot see
what the service does with the data.

## Manage

- **Switch off**: its blocks, tabs and pages disappear, its token stops working, and its steps fail with a message.
  Connections and steps are kept.
- **Update**: when a plugin changes what it adds or asks for, that takes effect only after you review it with
  **Check for update**.
- **Remove**: possible once no connection or pipeline step uses it.

When a plugin does not answer, only its own blocks show an error. **Plugins** shows the last failure.
