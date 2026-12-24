import type { CSSProperties } from 'react'
import type { ReportsSpecOrderItem } from '@/lib/api/generated/model'

export type ReportColumn = ReportsSpecOrderItem

/** Column widths of the reports table: [with room for all columns, in a narrow table]. */
const SIZE: Record<ReportColumn, [string, string]> = {
  ID: ['4.5rem', '3.5rem'],
  TITLE: ['minmax(0,1fr)', 'minmax(0,1fr)'],
  PROJECT: ['9rem', '7rem'],
  SEVERITY: ['6.5rem', '6.5rem'],
  STATUS: ['8rem', '7.5rem'],
  WORKFLOW: ['7rem', '7rem'],
  RECEIVED: ['7.5rem', '7rem'],
}

/** A narrow table keeps this many columns, the first of these that the layout shows, so the title keeps its room. */
const NARROW_COLUMNS = 5
const PRIORITY: ReportColumn[] = ['TITLE', 'ID', 'RECEIVED', 'STATUS', 'SEVERITY', 'WORKFLOW', 'PROJECT']

export function narrowColumns(columns: ReportColumn[]): ReportColumn[] {
  const kept = PRIORITY.filter((c) => columns.includes(c)).slice(0, NARROW_COLUMNS)
  return columns.filter((c) => kept.includes(c))
}

/** The table's width decides, not the window's: a sidebar or filters beside the table leave it less room. */
export const GRID = 'grid grid-cols-(--narrow) items-center gap-3 px-4 @min-[60rem]:grid-cols-(--wide)'

export const gridColumns = (columns: ReportColumn[]) => ({
  '--wide': columns.map((c) => SIZE[c][0]).join(' '),
  '--narrow': narrowColumns(columns).map((c) => SIZE[c][1]).join(' '),
}) as CSSProperties

export const wideOnly = (column: ReportColumn, columns: ReportColumn[]) => (narrowColumns(columns).includes(column) ? '' : '@max-[60rem]:hidden')
