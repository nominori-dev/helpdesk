import { defineConfig } from 'vitepress'

const repo = 'https://github.com/nominori-dev/helpdesk'

// Site for docs/ (see development/documentation.md). DOCS_BASE is the path the site is served under,
// e.g. /helpdesk/ on GitHub Pages; the docs workflow sets it.
export default defineConfig({
  title: 'Helpdesk',
  description: 'Bug-report collector: routes reports by project and runs a pipeline per project.',
  base: process.env.DOCS_BASE ?? '/',
  cleanUrls: true,
  lastUpdated: true,
  // esbuild 0.28 cannot lower destructuring to VitePress's default es2020-era targets
  vite: { build: { target: 'es2022' } },
  // GitHub shows README.md for a folder; the site serves it as the folder's index page.
  rewrites: { 'adr/README.md': 'adr/index.md' },
  srcExclude: ['node_modules/**', 'scripts/**'],
  themeConfig: {
    nav: [
      { text: 'Guide', link: '/guide/', activeMatch: '^/guide/' },
      { text: 'API', link: '/reference/api', activeMatch: '^/reference/' },
      { text: 'Development', link: '/development/', activeMatch: '^/development/' },
      { text: 'Decisions', link: '/adr/', activeMatch: '^/adr/' },
      { text: 'Changelog', link: '/changelog' },
    ],
    sidebar: {
      '/guide/': [
        {
          text: 'Guide',
          items: [
            { text: 'Introduction', link: '/guide/' },
            { text: 'Sending reports', link: '/guide/sending-reports' },
            { text: 'Issue status sync', link: '/guide/issue-sync' },
            { text: 'Live telemetry', link: '/guide/telemetry' },
            { text: 'AI agents (MCP)', link: '/guide/ai-agents' },
            { text: 'Layouts', link: '/guide/layouts' },
            { text: 'Plugins', link: '/guide/plugins' },
            { text: 'Web SSH (deprecated)', link: '/guide/ssh' },
            { text: 'Deployment', link: '/guide/deployment' },
          ],
        },
        {
          text: 'Reference',
          items: [
            { text: 'Public API', link: '/reference/api' },
            { text: 'Plugin API', link: '/reference/plugin-api' },
            { text: 'Plugin UI components', link: '/reference/plugin-ui' },
          ],
        },
      ],
      '/reference/': [
        {
          text: 'Reference',
          items: [
            { text: 'Public API', link: '/reference/api' },
            { text: 'Plugin API', link: '/reference/plugin-api' },
            { text: 'Plugin UI components', link: '/reference/plugin-ui' },
          ],
        },
        { text: 'Guide', items: [{ text: 'Sending reports', link: '/guide/sending-reports' }] },
        { text: 'Development', items: [{ text: 'Building plugins', link: '/development/plugins' }] },
      ],
      '/development/': [
        {
          text: 'Development',
          items: [
            { text: 'Local setup', link: '/development/' },
            { text: 'Building plugins', link: '/development/plugins' },
            { text: 'Releasing', link: '/development/releasing' },
            { text: 'Documentation', link: '/development/documentation' },
            { text: 'Frontend design spec', link: '/development/frontend-design' },
          ],
        },
        {
          text: 'Roadmap',
          items: [
            { text: 'Milestone 1: frontend preparation', link: '/project/milestone-1-frontend-preparation' },
            { text: 'Milestone 2: admin frontend', link: '/project/milestone-2-admin-frontend' },
          ],
        },
      ],
      '/project/': [
        {
          text: 'Roadmap',
          items: [
            { text: 'Milestone 1: frontend preparation', link: '/project/milestone-1-frontend-preparation' },
            { text: 'Milestone 2: admin frontend', link: '/project/milestone-2-admin-frontend' },
          ],
        },
      ],
      '/adr/': [
        {
          text: 'Decisions',
          items: [
            { text: 'Overview', link: '/adr/' },
            { text: '0001 Public and internal API', link: '/adr/0001-split-public-and-internal-api' },
            { text: '0002 REST + OpenAPI', link: '/adr/0002-rest-openapi-for-internal-api' },
            { text: '0003 Durable pipeline events', link: '/adr/0003-durable-pipeline-events' },
            { text: '0004 Frontend data in the backend', link: '/adr/0004-frontend-data-in-backend' },
            { text: '0005 Frontend stack', link: '/adr/0005-frontend-stack' },
            { text: '0006 Two-way issue sync', link: '/adr/0006-two-way-issue-sync' },
            { text: '0007 Browser vault', link: '/adr/0007-browser-vault' },
            { text: '0008 Live-only telemetry', link: '/adr/0008-live-only-telemetry' },
            { text: '0009 Web SSH (deprecated)', link: '/adr/0009-web-ssh-browser-keys' },
            { text: '0010 Background monitoring', link: '/adr/0010-background-app-monitoring' },
            { text: '0011 AI agents over MCP', link: '/adr/0011-mcp-agent-access' },
            { text: '0012 UI layouts', link: '/adr/0012-ui-layouts' },
            { text: '0013 Plugins', link: '/adr/0013-plugins' },
          ],
        },
      ],
    },
    search: { provider: 'local' },
    socialLinks: [{ icon: 'github', link: repo }],
    editLink: { pattern: `${repo}/edit/master/docs/:path`, text: 'Edit this page on GitHub' },
    outline: [2, 3],
  },
})
