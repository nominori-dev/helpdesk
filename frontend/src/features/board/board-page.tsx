import {
  type Announcements,
  closestCenter,
  type CollisionDetection,
  DndContext,
  type DragEndEvent,
  type DragOverEvent,
  DragOverlay,
  type DragStartEvent,
  KeyboardCode,
  type KeyboardCoordinateGetter,
  KeyboardSensor,
  MouseSensor,
  pointerWithin,
  TouchSensor,
  useSensor,
  useSensors,
} from '@dnd-kit/core'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { Eye, Plus, SearchX } from 'lucide-react'
import { LayoutGroup } from 'motion/react'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { EmptyState } from '@/components/empty-state'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { useProjectList } from '@/lib/api/generated/project/project'
import { getReportBoardQueryKey, reportMoveToWorkflow, useReportBoard } from '@/lib/api/generated/report/report'
import type { BoardColumnDto } from '@/lib/api/generated/model'
import { useLayoutSpec } from '@/lib/layout'
import { cn } from '@/lib/utils'
import { useNewIssue } from '@/features/reports/new-issue'
import { LiftedCard } from './board-card'
import { BoardColumn } from './board-column'
import { findCard, insertionIndex, moveCard, type WorkflowStatus } from './board-state'

const ANY = '__any'

/** Pointer: the column under the pointer. Keyboard (no pointer): the closest column. */
const collision: CollisionDetection = (args) => {
  const hits = pointerWithin(args)
  return hits.length ? hits : closestCenter(args)
}

/** Arrow keys jump to the previous or next status (beside or above/below, by layout) instead of nudging the card. */
const statusJump: KeyboardCoordinateGetter = (event, { context }) => {
  const { collisionRect, droppableRects, droppableContainers } = context
  if (!collisionRect) return undefined
  const forward = event.code === KeyboardCode.Right || event.code === KeyboardCode.Down
  if (!forward && event.code !== KeyboardCode.Left && event.code !== KeyboardCode.Up) return undefined
  event.preventDefault()
  const areas = droppableContainers
    .getEnabled()
    .map((c) => droppableRects.get(c.id))
    .filter((r): r is NonNullable<typeof r> => !!r)
    .sort((a, b) => a.top - b.top || a.left - b.left)
  const x = collisionRect.left + collisionRect.width / 2
  const current = areas.findIndex((r) => x >= r.left && x <= r.left + r.width && collisionRect.top >= r.top && collisionRect.top <= r.top + r.height)
  const target = areas[Math.min(areas.length - 1, Math.max(0, (current === -1 ? 0 : current) + (forward ? 1 : -1)))]
  if (!target) return undefined
  return { x: target.left + target.width / 2 - collisionRect.width / 2, y: target.top + 48 }
}

export function BoardPage({ projectId }: { projectId?: number }) {
  const { t } = useTranslation(['board', 'common', 'layout'])
  const navigate = useNavigate({ from: '/board' })
  const queryClient = useQueryClient()
  const params = projectId ? { projectId } : undefined
  const boardKey = getReportBoardQueryKey(params)
  const board = useReportBoard(params)
  const projects = useProjectList()
  const openNewIssue = useNewIssue()

  const layout = useLayoutSpec().board
  const rows = layout.view === 'ROWS'
  // Statuses the layout hides, opened for now by the user
  const [opened, setOpened] = useState<WorkflowStatus[]>([])

  const [activeId, setActiveId] = useState<number | null>(null)
  const [overColumn, setOverColumn] = useState<WorkflowStatus | null>(null)
  const [activeHeight, setActiveHeight] = useState(0)
  // Local optimistic layer: applied in the same render as the drop, so the card flies straight to its new slot.
  const [pending, setPending] = useState<{ id: number; to: WorkflowStatus } | null>(null)
  const [droppedId, setDroppedId] = useState<number | null>(null)

  const columns = useMemo<BoardColumnDto[]>(() => {
    const data = board.data ?? []
    return pending ? moveCard(data, pending.id, pending.to) : data
  }, [board.data, pending])

  const isShown = (s: WorkflowStatus) => !layout.hidden.includes(s) || opened.includes(s)
  const arranged = layout.order.flatMap((s) => columns.find((c) => c.status === s) ?? [])
  const visible = arranged.filter((c) => isShown(c.status))
  const collapsed = arranged.filter((c) => !isShown(c.status))
  const visibleCount = layout.order.filter(isShown).length
  // Columns scroll sideways when they do not fit; rows let their cards wrap instead.
  const area = rows ? 'grid gap-3' : 'grid gap-3 overflow-x-auto'
  const areaStyle = rows ? undefined : { gridTemplateColumns: `repeat(${visibleCount}, minmax(15rem, 1fr))` }

  // Drop the optimistic layer once the server data shows the move.
  useEffect(() => {
    if (pending && board.data && findCard(board.data, pending.id)?.column === pending.to) setPending(null)
  }, [pending, board.data])

  useEffect(() => {
    if (droppedId === null) return
    const id = window.setTimeout(() => setDroppedId(null), 220)
    return () => window.clearTimeout(id)
  }, [droppedId])

  const label = (status: WorkflowStatus | null) => (status ? t(`common:workflowStatus.${status}`) : '')

  const move = useMutation({
    mutationFn: ({ id, to }: { id: number; to: WorkflowStatus }) => reportMoveToWorkflow(id, { status: to }),
    onSuccess: (_, { id, to }) => {
      queryClient.setQueryData<BoardColumnDto[]>(boardKey, (old) => (old ? moveCard(old, id, to) : old))
      void queryClient.invalidateQueries({ queryKey: ['/internal/api/reports'] })
    },
    onError: (_, { id }) => {
      setPending(null) // the card animates back to where it was
      toast.error(t('board:moveFailed', { id }))
    },
  })

  const sensors = useSensors(
    useSensor(MouseSensor, { activationConstraint: { distance: 5 } }),
    // Touch: hold to pick a card up, so that swiping over cards still scrolls.
    useSensor(TouchSensor, { activationConstraint: { delay: 200, tolerance: 8 } }),
    useSensor(KeyboardSensor, { coordinateGetter: statusJump }),
  )

  const active = activeId !== null ? findCard(columns, activeId) : null

  const onDragStart = ({ active: a }: DragStartEvent) => {
    setActiveId(Number(a.id))
    setActiveHeight(a.rect.current.initial?.height ?? 120)
    document.body.style.cursor = 'grabbing'
  }
  const onDragOver = ({ over }: DragOverEvent) => setOverColumn((over?.id as WorkflowStatus | undefined) ?? null)
  const reset = () => {
    setActiveId(null)
    setOverColumn(null)
    document.body.style.cursor = ''
  }
  const onDragEnd = ({ active: a, over }: DragEndEvent) => {
    const id = Number(a.id)
    const to = over?.id as WorkflowStatus | undefined
    const from = findCard(columns, id)?.column
    reset()
    setDroppedId(id)
    if (!to || !from || to === from) return
    setPending({ id, to })
    move.mutate({ id, to })
  }

  const cardTitle = (id: string | number) => {
    const found = findCard(columns, Number(id))
    return found ? `#${found.card.id} ${found.card.title}` : `#${id}`
  }
  const announcements: Announcements = {
    onDragStart: ({ active: a }) => t('board:a11y.pickedUp', { title: cardTitle(a.id) }),
    onDragOver: ({ active: a, over }) =>
      over ? t('board:a11y.over', { title: cardTitle(a.id), column: label(over.id as WorkflowStatus) }) : t('board:a11y.notOver', { title: cardTitle(a.id) }),
    onDragEnd: ({ active: a, over }) =>
      over ? t('board:a11y.dropped', { title: cardTitle(a.id), column: label(over.id as WorkflowStatus) }) : t('board:a11y.cancelled', { title: cardTitle(a.id) }),
    onDragCancel: ({ active: a }) => t('board:a11y.cancelled', { title: cardTitle(a.id) }),
  }

  const openReport = useCallback(
    (id: number) => void navigate({ to: '/reports/$id', params: { id: String(id) } }),
    [navigate],
  )

  return (
    <>
      <PageHeader
        title={t('board:title')}
        description={t('board:description')}
        actions={
          <>
          <Select
            value={projectId ? String(projectId) : ANY}
            onValueChange={(v) => void navigate({ search: { projectId: v === ANY ? undefined : Number(v) }, replace: true })}
          >
            <SelectTrigger size="sm" className="min-w-40">
              <SelectValue />
            </SelectTrigger>
            <SelectContent align="end">
              <SelectItem value={ANY}>{t('board:allProjects')}</SelectItem>
              {(projects.data ?? []).map((p) => (
                <SelectItem key={p.id} value={String(p.id)}>
                  {p.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Button size="sm" onClick={() => openNewIssue(projectId)}>
            <Plus />
            {t('common:actions.newIssue')}
          </Button>
          </>
        }
      />

      {board.isError ? (
        <EmptyState
          icon={SearchX}
          title={t('common:state.error')}
          description={t('common:state.errorDescription')}
          action={<Button size="sm" variant="outline" onClick={() => void board.refetch()}>{t('common:actions.retry')}</Button>}
        />
      ) : !board.data ? (
        <div className={area} style={areaStyle}>
          {Array.from({ length: visibleCount }, (_, c) => (
            <div key={c} className={cn('flex flex-col gap-2 rounded-xl bg-muted/40 p-2', !rows && 'min-h-[28rem]')}>
              <Skeleton className="mx-2 mt-1 mb-2 h-4 w-24" />
              {Array.from({ length: rows ? 1 : 3 - (c % 2) }, (_, i) => <Skeleton key={i} className="h-28 rounded-lg" />)}
            </div>
          ))}
        </div>
      ) : (
        <DndContext
          sensors={sensors}
          collisionDetection={collision}
          onDragStart={onDragStart}
          onDragOver={onDragOver}
          onDragEnd={onDragEnd}
          onDragCancel={() => {
            if (activeId !== null) setDroppedId(activeId)
            reset()
          }}
          accessibility={{ announcements, screenReaderInstructions: { draggable: t('board:a11y.instructions') } }}
        >
          <LayoutGroup id="board">
            <div className={cn(area, 'pb-2')} style={areaStyle}>
              {visible.map((column) => (
                <BoardColumn
                  key={column.status}
                  column={column}
                  rows={rows}
                  droppedId={droppedId}
                  onOpen={openReport}
                  placeholder={
                    active && overColumn === column.status && active.column !== column.status
                      ? { index: insertionIndex(column.items, active.card), height: activeHeight }
                      : null
                  }
                />
              ))}
            </div>
            {collapsed.length > 0 && (
              <div className="mt-2 flex flex-wrap gap-2">
                {collapsed.map((c) => (
                  <Button key={c.status} variant="outline" size="sm" className="border-dashed text-muted-foreground" onClick={() => setOpened((o) => [...o, c.status])}>
                    <Eye />
                    {t('layout:board.openStatus', { status: label(c.status), count: c.items.length })}
                  </Button>
                ))}
              </div>
            )}
            {/* No drop animation from dnd-kit: the shared layoutId lets Motion fly the card into its slot. */}
            <DragOverlay dropAnimation={null}>{active ? <LiftedCard card={active.card} /> : null}</DragOverlay>
          </LayoutGroup>
        </DndContext>
      )}
    </>
  )
}
