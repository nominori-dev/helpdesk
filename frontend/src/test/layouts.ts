import type { LayoutDto, LayoutSpec } from '@/lib/api/generated/model'

/** The default layout, as the backend sends it (LayoutSpec.kt). */
export const DEFAULT_SPEC: LayoutSpec = {
  shell: { nav: 'TOP', navLabels: 'TEXT', width: 'NORMAL', density: 'COMFORTABLE', corners: 'ROUNDED', startPage: 'REPORTS' },
  pages: { order: ['REPORTS', 'BOARD', 'PROJECTS', 'CONNECTIONS', 'PLUGINS', 'TELEMETRY', 'SSH', 'USERS', 'SETTINGS'], hidden: [] },
  reports: { view: 'TABLE', filters: 'TOP', order: ['ID', 'TITLE', 'PROJECT', 'SEVERITY', 'STATUS', 'WORKFLOW', 'RECEIVED'], hidden: [] },
  board: { view: 'COLUMNS', order: ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'], hidden: [], hiddenFields: [] },
  report: {
    sidebarPosition: 'RIGHT',
    order: ['DESCRIPTION', 'REPRO_STEPS', 'STACK_TRACE', 'SUMMARY', 'METADATA', 'DETAILS', 'PIPELINE', 'LINKED_ISSUES'],
    sidebar: ['DETAILS', 'PIPELINE', 'LINKED_ISSUES'],
    hidden: [],
  },
  projects: { view: 'GRID' },
  telemetry: { view: 'GRID', charts: 'MEDIUM' },
  settings: { order: ['PROFILE', 'APPEARANCE', 'LAYOUTS', 'PASSWORD', 'VAULT', 'AGENTS'], hidden: [] },
}

export const layoutDto = (id: string, patch: Partial<LayoutDto> = {}): LayoutDto => ({ id, name: id, builtIn: true, spec: DEFAULT_SPEC, ...patch })
