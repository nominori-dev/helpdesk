import { describe, expect, it } from 'vitest'
import type { BoardColumnDto, ReportRow } from '@/lib/api/generated/model'
import { insertionIndex, moveCard } from './board-state'

const card = (id: number, receivedAt: string, workflowStatus: ReportRow['workflowStatus']): ReportRow => ({
  id,
  title: `#${id}`,
  project: 'Default',
  projectId: 1,
  severity: 'MEDIUM',
  status: 'MANUAL',
  workflowStatus,
  source: 'MANUAL',
  receivedAt,
})

const board = (): BoardColumnDto[] => [
  { status: 'OPEN', label: 'Open', items: [card(3, '2026-12-11T10:00:00Z', 'OPEN'), card(1, '2026-12-09T10:00:00Z', 'OPEN')] },
  { status: 'IN_PROGRESS', label: 'In progress', items: [card(4, '2026-12-12T10:00:00Z', 'IN_PROGRESS'), card(2, '2026-12-10T10:00:00Z', 'IN_PROGRESS')] },
  { status: 'RESOLVED', label: 'Resolved', items: [] },
  { status: 'CLOSED', label: 'Closed', items: [] },
]

describe('board state', () => {
  it('moves a card into its date-sorted slot and updates its status', () => {
    const before = board()
    const after = moveCard(before, 3, 'IN_PROGRESS')
    expect(after[0]!.items.map((i) => i.id)).toEqual([1])
    expect(after[1]!.items.map((i) => i.id)).toEqual([4, 3, 2])
    expect(after[1]!.items[1]!.workflowStatus).toBe('IN_PROGRESS')
    // the original board is untouched (safe for optimistic cache updates and rollback)
    expect(before[0]!.items.map((i) => i.id)).toEqual([3, 1])
  })

  it('leaves the board unchanged for same-column drops and unknown cards', () => {
    const before = board()
    expect(moveCard(before, 3, 'OPEN')).toBe(before)
    expect(moveCard(before, 99, 'CLOSED')).toBe(before)
  })

  it('computes where a card will land', () => {
    const items = board()[1]!.items
    expect(insertionIndex(items, card(9, '2026-12-13T00:00:00Z', 'OPEN'))).toBe(0)
    expect(insertionIndex(items, card(9, '2026-12-11T00:00:00Z', 'OPEN'))).toBe(1)
    expect(insertionIndex(items, card(9, '2026-12-01T00:00:00Z', 'OPEN'))).toBe(2)
  })
})
