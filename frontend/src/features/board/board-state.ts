import type { BoardColumnDto, ReportRow } from '@/lib/api/generated/model'

export type WorkflowStatus = BoardColumnDto['status']

/** Board order, same as the backend: newest first, id as tie-breaker. */
export function compareCards(a: ReportRow, b: ReportRow): number {
  return b.receivedAt.localeCompare(a.receivedAt) || b.id - a.id
}

/** Index at which [card] will appear in [items] once moved there (ignoring the card itself). */
export function insertionIndex(items: ReportRow[], card: ReportRow): number {
  const others = items.filter((i) => i.id !== card.id)
  const index = others.findIndex((i) => compareCards(card, i) < 0)
  return index === -1 ? others.length : index
}

export function findCard(columns: BoardColumnDto[], id: number): { card: ReportRow; column: WorkflowStatus } | null {
  for (const column of columns) {
    const card = column.items.find((i) => i.id === id)
    if (card) return { card, column: column.status }
  }
  return null
}

/** Immutable move of a card to another column, placed in board order. Unknown cards leave the board unchanged. */
export function moveCard(columns: BoardColumnDto[], id: number, to: WorkflowStatus): BoardColumnDto[] {
  const found = findCard(columns, id)
  if (!found || found.column === to) return columns
  const moved: ReportRow = { ...found.card, workflowStatus: to }
  return columns.map((column) => {
    if (column.status === found.column) return { ...column, items: column.items.filter((i) => i.id !== id) }
    if (column.status === to) {
      const items = [...column.items]
      items.splice(insertionIndex(items, moved), 0, moved)
      return { ...column, items }
    }
    return column
  })
}
