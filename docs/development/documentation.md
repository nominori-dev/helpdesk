# Documentation

The public site is built with [VitePress](https://vitepress.dev) from `docs/`. It contains only what people who use and
run Helpdesk need: `guide/`, `reference/` and the changelog. The other folders are for contributors and are read in the
repository (`srcExclude` in `docs/.vitepress/config.ts`).

Docs change in the same pull request as the code they describe.

```bash
npm --prefix docs install
npm --prefix docs run dev      # http://localhost:5173 with live reload
npm --prefix docs run build    # static site in docs/.vitepress/dist; fails on dead links
```

## Where things go

| Folder | Content |
|---|---|
| `guide/` | For people running Helpdesk and sending reports: setup, deployment, operations. |
| `reference/` | Generated reference. Do not edit its `.md` files. |
| `development/` | For contributors: local setup, releasing, design specs. |
| `adr/` | Architecture decisions, one numbered file each; a changed decision gets a new ADR. |
| `project/` | Milestone plans. |

New site pages need an entry in the sidebar in `docs/.vitepress/config.ts` and must not link to contributor folders
(the build fails on such dead links). Link to other pages with relative `.md`
paths, so the links work both on GitHub and on the site. Link to files outside `docs/` with full GitHub URLs.

## API reference

The backend's tests write three documents to `reference/`: `public-api.json`, `plugin-api.json` (OpenAPI) and
`plugin-ui.json` (the components plugins can use). They are committed so that changes show up in review.
`npm run reference` (run by `dev` and `build`) turns them into pages. After changing one of them:

```bash
./gradlew test --tests '*OpenApiExportTest'   # public-api.json, plugin-api.json
./gradlew test --tests '*UiCatalogTest'       # plugin-ui.json; then: npm --prefix plugin-sdk run generate
```

CI fails when a committed document differs from the code.

## Publishing

The [docs workflow](https://github.com/nominori-dev/helpdesk/blob/master/.github/workflows/docs.yml) builds the
site on every pull request that touches `docs/` and deploys it to GitHub Pages from `master`. Pages must be
enabled once in the repository settings (**Settings → Pages → Source: GitHub Actions**); on a private repository
this needs a paid GitHub plan.
