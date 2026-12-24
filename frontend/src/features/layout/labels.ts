import type { TFunction } from 'i18next'
import type { CustomizeNs } from './namespaces'
import type { BoardSpecHiddenFieldsItem, LayoutDto, ReportDetailSpecOrderItem, ReportsSpecOrderItem, SettingsSpecOrderItem } from '@/lib/api/generated/model'

type T = TFunction<CustomizeNs>

/** Items are named as on the pages themselves. */
export const columnLabel = (t: T, c: ReportsSpecOrderItem) => t(`reports:columns.${COLUMN_KEY[c]}`)
export const COLUMN_KEY = {
  ID: 'id', TITLE: 'title', PROJECT: 'project', SEVERITY: 'severity', STATUS: 'status', WORKFLOW: 'workflow', RECEIVED: 'received',
} as const satisfies Record<ReportsSpecOrderItem, string>

export const fieldLabel = (t: T, f: BoardSpecHiddenFieldsItem) => (f === 'AGENT' ? t('common:source.AGENT') : columnLabel(t, f))

const BLOCK_KEY = {
  DESCRIPTION: 'description', REPRO_STEPS: 'reproSteps', STACK_TRACE: 'stackTrace', SUMMARY: 'summary', METADATA: 'metadata',
  DETAILS: 'details', PIPELINE: 'pipeline', LINKED_ISSUES: 'linkedIssues',
} as const satisfies Record<ReportDetailSpecOrderItem, string>
export const blockLabel = (t: T, b: ReportDetailSpecOrderItem) => t(`reports:detail.${BLOCK_KEY[b]}`)

const SECTION_KEY = {
  PROFILE: 'settings:profile.title', APPEARANCE: 'settings:appearance.title', LAYOUTS: 'layout:title', PASSWORD: 'settings:password.title',
  VAULT: 'vault:title', AGENTS: 'agents:title',
} as const satisfies Record<SettingsSpecOrderItem, string>
export const sectionLabel = (t: T, s: SettingsSpecOrderItem) => t(SECTION_KEY[s])

/** Built-in layouts are translated by id; the user's own keep the name they were given. */
export function layoutText(t: T, layout: LayoutDto): { name: string; description?: string } {
  if (!layout.builtIn) return { name: layout.name, description: layout.description ?? undefined }
  const id = layout.id as 'DEFAULT'
  return { name: t(`layout:builtIn.${id}.name`, { defaultValue: layout.name }), description: t(`layout:builtIn.${id}.description`, { defaultValue: layout.description ?? '' }) }
}
