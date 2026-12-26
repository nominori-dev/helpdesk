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
  // The site is for people who use and run Helpdesk; contributor docs are read in the repository.
  srcExclude: ['node_modules/**', 'scripts/**', 'adr/**', 'development/**', 'project/**'],
  themeConfig: {
    nav: [
      { text: 'Guide', link: '/guide/', activeMatch: '^/guide/' },
      { text: 'API', link: '/reference/api', activeMatch: '^/reference/' },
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
            { text: 'Performance', link: '/guide/performance' },
            { text: 'AI agents (MCP)', link: '/guide/ai-agents' },
            { text: 'Layouts', link: '/guide/layouts' },
            { text: 'Plugins', link: '/guide/plugins' },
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
      ],
    },
    search: { provider: 'local' },
    socialLinks: [{ icon: 'github', link: repo }],
    outline: [2, 3],
  },
})
