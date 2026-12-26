# Example plugin

Creates pretend tickets for reports and uses every extension point of [plugins](../../docs/development/plugins.md): a
connection type, a pipeline action, two blocks on the report page, a project tab, two pages and events. Tickets are kept
in memory. Needs Node 22.18 or newer; there is nothing to install.

1. Start Helpdesk, then the plugin: `node samples/plugin-demo/plugin.ts` (port 8099, `PORT` changes it).
2. In Helpdesk, open **Plugins → Install plugin** and enter `http://localhost:8099`.
3. Restart the plugin with the credentials shown:

   ```bash
   HELPDESK_URL=http://localhost:8080 HELPDESK_SIGNING_SECRET=hds_… HELPDESK_PLUGIN_TOKEN=hdx_… node samples/plugin-demo/plugin.ts
   ```

4. Add a **Demo ticket account** connection (any token works), then a **Create demo ticket** step to a pipeline.

**More → Component gallery** shows every component ([gallery.ts](gallery.ts)).
