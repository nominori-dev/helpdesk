# Helpdesk plugin SDK

TypeScript SDK for [Helpdesk plugins](../docs/development/plugins.md), without runtime dependencies:

- **Components** (`Stack`, `Table`, `Form`, …): functions for every component a plugin can show.
- **`serve` / `createHandler`**: manifest, signature check and dispatch of Helpdesk's calls.
- **`HelpdeskClient`**: the plugin API.

Start with the [guide](../docs/development/plugins.md) and the [example](../samples/plugin-demo/plugin.ts).

```bash
npm install
npm run typecheck    # also checks samples/plugin-demo
npm test
npm run build        # dist/
npm run generate     # components from docs/reference/plugin-ui.json, after ./gradlew test --tests '*UiCatalogTest'
```
