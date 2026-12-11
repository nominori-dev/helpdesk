import {
  closestCenter, DndContext, type DragEndEvent, DragOverlay, type DragStartEvent, KeyboardSensor, type Modifier,
  PointerSensor, useDndMonitor, useSensor, useSensors,
} from '@dnd-kit/core'
import { arrayMove, SortableContext, sortableKeyboardCoordinates, useSortable, verticalListSortingStrategy } from '@dnd-kit/sortable'
import { CSS } from '@dnd-kit/utilities'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { GitBranch, GripVertical, MoreHorizontal, Pencil, Plus, SearchX, Trash2, Workflow } from 'lucide-react'
import { AnimatePresence, motion, useMotionValue, useSpring, useTransform, useVelocity } from 'motion/react'
import { memo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { EmptyState } from '@/components/empty-state'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { Skeleton } from '@/components/ui/skeleton'
import { Switch } from '@/components/ui/switch'
import { errorMessage } from '@/lib/api/errors'
import type { StepDto, StepTypeDto } from '@/lib/api/generated/model'
import {
  getPipelineStepListQueryKey, pipelineStepDelete, pipelineStepMove, pipelineStepSetEnabled, usePipelineStepList,
  usePipelineStepStepTypes,
} from '@/lib/api/generated/pipeline-step/pipeline-step'
import { listItem, spring } from '@/lib/motion'
import { cn } from '@/lib/utils'
import { StepSheet } from './step-sheet'

const restrictToVerticalAxis: Modifier = ({ transform }) => ({ ...transform, x: 0 })

interface Move { id: number; delta: number; from: number; to: number }

export function PipelineEditor({ projectId }: { projectId: number }) {
  const { t } = useTranslation(['projects', 'common'])
  const queryClient = useQueryClient()
  const key = getPipelineStepListQueryKey(projectId)
  const steps = usePipelineStepList(projectId)
  const stepTypes = usePipelineStepStepTypes()
  const [sheet, setSheet] = useState<{ open: boolean; step: StepDto | null }>({ open: false, step: null })
  const [deleting, setDeleting] = useState<StepDto | null>(null)
  const [activeId, setActiveId] = useState<number | null>(null)
  const [droppedId, setDroppedId] = useState<number | null>(null)

  const list = steps.data ?? []
  const types = stepTypes.data ?? []

  const move = useMutation({
    mutationFn: ({ id, delta }: Move) => pipelineStepMove(id, { delta }),
    onMutate: async ({ from, to }: Move) => {
      await queryClient.cancelQueries({ queryKey: key })
      const previous = queryClient.getQueryData<StepDto[]>(key)
      queryClient.setQueryData<StepDto[]>(key, (old) => (old ? arrayMove(old, from, to) : old))
      return { previous }
    },
    onError: (e, _, ctx) => {
      queryClient.setQueryData(key, ctx?.previous)
      toast.error(errorMessage(e, t('projects:steps.moveFailed')))
    },
    onSettled: () => void queryClient.invalidateQueries({ queryKey: key }),
  })

  const toggle = useMutation({
    mutationFn: ({ id, enabled }: { id: number; enabled: boolean }) => pipelineStepSetEnabled(id, { enabled }),
    onMutate: async ({ id, enabled }) => {
      await queryClient.cancelQueries({ queryKey: key })
      const previous = queryClient.getQueryData<StepDto[]>(key)
      queryClient.setQueryData<StepDto[]>(key, (old) => old?.map((s) => (s.id === id ? { ...s, enabled } : s)))
      return { previous }
    },
    onError: (e, _, ctx) => {
      queryClient.setQueryData(key, ctx?.previous)
      toast.error(errorMessage(e, t('common:state.error')))
    },
  })

  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 4 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  )

  const onDragStart = ({ active }: DragStartEvent) => {
    setActiveId(Number(active.id))
    document.body.style.cursor = 'grabbing'
  }
  const onDragEnd = ({ active, over }: DragEndEvent) => {
    setActiveId(null)
    document.body.style.cursor = ''
    setDroppedId(Number(active.id))
    window.setTimeout(() => setDroppedId(null), 220)
    if (!over || active.id === over.id) return
    const from = list.findIndex((s) => s.id === active.id)
    const to = list.findIndex((s) => s.id === over.id)
    if (from < 0 || to < 0) return
    move.mutate({ id: Number(active.id), delta: to - from, from, to })
  }

  const typeLabel = (step: StepDto) => types.find((x) => x.type === step.type)?.label ?? t(`common:connectionType.${step.type}`)
  const active = list.find((s) => s.id === activeId)

  if (steps.isError) {
    return <EmptyState icon={SearchX} title={t('common:state.error')} description={t('common:state.errorDescription')} action={<Button size="sm" variant="outline" onClick={() => void steps.refetch()}>{t('common:actions.retry')}</Button>} />
  }

  return (
    <>
      <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 className="font-medium">{t('projects:steps.title')}</h2>
          <p className="text-[13px] text-muted-foreground">{t('projects:steps.description')}</p>
        </div>
        <Button size="sm" disabled={!types.length} onClick={() => setSheet({ open: true, step: null })}>
          <Plus />
          {t('projects:steps.add')}
        </Button>
      </div>

      {!steps.data ? (
        <div className="grid gap-2">{Array.from({ length: 3 }, (_, i) => <Skeleton key={i} className="h-16 rounded-lg" />)}</div>
      ) : list.length === 0 ? (
        <EmptyState
          icon={Workflow}
          title={t('projects:steps.emptyTitle')}
          description={t('projects:steps.emptyDescription')}
          action={<Button size="sm" variant="outline" disabled={!types.length} onClick={() => setSheet({ open: true, step: null })}><Plus />{t('projects:steps.add')}</Button>}
        />
      ) : (
        <DndContext sensors={sensors} collisionDetection={closestCenter} modifiers={[restrictToVerticalAxis]} onDragStart={onDragStart} onDragEnd={onDragEnd} onDragCancel={() => { setActiveId(null); document.body.style.cursor = '' }}>
          <SortableContext items={list.map((s) => s.id)} strategy={verticalListSortingStrategy}>
            <ol className="relative grid gap-2">
              <AnimatePresence initial={false}>
                {list.map((step, i) => (
                  <SortableStep
                    key={step.id}
                    step={step}
                    index={i}
                    label={typeLabel(step)}
                    dropped={droppedId === step.id}
                    onToggle={(enabled) => toggle.mutate({ id: step.id, enabled })}
                    onEdit={() => setSheet({ open: true, step })}
                    onDelete={() => setDeleting(step)}
                  />
                ))}
              </AnimatePresence>
            </ol>
          </SortableContext>
          <DragOverlay dropAnimation={{ duration: 220, easing: 'cubic-bezier(0.2, 0.9, 0.3, 1.2)' }}>
            {active ? <LiftedStep step={active} index={list.indexOf(active)} label={typeLabel(active)} /> : null}
          </DragOverlay>
        </DndContext>
      )}

      <StepSheet open={sheet.open} onOpenChange={(open) => setSheet((s) => ({ ...s, open }))} projectId={projectId} step={sheet.step} stepTypes={types as StepTypeDto[]} />
      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={t('projects:steps.deleteTitle')}
        description={deleting ? t('projects:steps.deleteDescription', { step: deleting.description }) : undefined}
        confirmLabel={t('common:actions.delete')}
        onConfirm={async () => {
          if (!deleting) return
          await pipelineStepDelete(deleting.id)
          await queryClient.invalidateQueries({ queryKey: key })
          toast.success(t('projects:steps.deleted'))
        }}
      />
    </>
  )
}

function StepBody({ step, index, label, inverted }: { step: StepDto; index: number; label: string; inverted?: boolean }) {
  const { t } = useTranslation(['projects', 'common'])
  const muted = inverted ? 'text-background/60' : 'text-muted-foreground'
  return (
    <div className="flex min-w-0 flex-1 items-center gap-3">
      <span className={cn('grid size-7 shrink-0 place-items-center rounded-full border font-mono text-xs tabular-nums', inverted ? 'border-background/30' : 'bg-muted/50')}>{index + 1}</span>
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center gap-2">
          <span className="truncate text-sm font-medium">{step.description || label}</span>
          {step.minSeverity && <Badge variant="outline" className={inverted ? 'border-background/30 text-background' : undefined}>≥ {t(`common:severity.${step.minSeverity}`)}</Badge>}
          {step.stopOnFailure && <Badge variant="outline" className={inverted ? 'border-background/30 text-background' : undefined}>{t('projects:steps.stops')}</Badge>}
        </div>
        <p className={cn('mt-0.5 flex items-center gap-1.5 truncate text-xs', muted)}>
          <GitBranch className="size-3 shrink-0" />
          {label}
          {step.connectionName && <span className="truncate">· {step.connectionName}</span>}
        </p>
      </div>
    </div>
  )
}

const SortableStep = memo(function SortableStep({ step, index, label, dropped, onToggle, onEdit, onDelete }: {
  step: StepDto
  index: number
  label: string
  dropped: boolean
  onToggle: (enabled: boolean) => void
  onEdit: () => void
  onDelete: () => void
}) {
  const { t } = useTranslation(['projects', 'common'])
  const { attributes, listeners, setNodeRef, setActivatorNodeRef, transform, transition, isDragging } = useSortable({ id: step.id })
  return (
    <motion.li
      ref={setNodeRef}
      {...listItem}
      exit={{ opacity: 0, height: 0, marginBottom: -8 }}
      style={{ transform: CSS.Translate.toString(transform), transition }}
      className={cn(
        'flex items-center gap-2 rounded-lg border p-2 pr-3 transition-colors duration-200',
        isDragging ? 'border-dashed border-foreground/25 bg-transparent opacity-40' : dropped ? 'border-foreground bg-foreground text-background' : 'bg-card',
        !step.enabled && !isDragging && !dropped && 'opacity-60',
      )}
    >
      <button
        ref={setActivatorNodeRef}
        type="button"
        aria-label={t('projects:steps.reorder')}
        {...attributes}
        {...listeners}
        className="grid h-9 w-6 shrink-0 cursor-grab touch-none place-items-center rounded text-muted-foreground outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring active:cursor-grabbing"
      >
        <GripVertical className="size-4" />
      </button>
      <button type="button" onClick={onEdit} className="flex min-w-0 flex-1 text-left">
        <StepBody step={step} index={index} label={label} inverted={dropped} />
      </button>
      <Switch checked={step.enabled} onCheckedChange={onToggle} aria-label={t('projects:steps.enabled')} />
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button variant="ghost" size="icon-sm" aria-label={t('common:actions.more')}><MoreHorizontal /></Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem onSelect={onEdit}><Pencil />{t('common:actions.edit')}</DropdownMenuItem>
          <DropdownMenuSeparator />
          <DropdownMenuItem variant="destructive" onSelect={onDelete}><Trash2 />{t('common:actions.delete')}</DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </motion.li>
  )
})

/** The lifted row under the pointer: same treatment as board cards (design 4.1), tilting with vertical speed. */
function LiftedStep({ step, index, label }: { step: StepDto; index: number; label: string }) {
  const y = useMotionValue(0)
  const velocity = useVelocity(y)
  const rotate = useSpring(useTransform(velocity, [-1600, 0, 1600], [-1.5, 0, 1.5], { clamp: true }), { stiffness: 300, damping: 28 })
  useDndMonitor({ onDragMove: (e) => y.set(e.delta.y) })
  return (
    <motion.div
      initial={{ scale: 1, boxShadow: '0 0 0 0 rgb(0 0 0 / 0)' }}
      animate={{ scale: 1.02, boxShadow: '0 22px 45px -14px rgb(0 0 0 / 0.45)' }}
      transition={spring.ui}
      style={{ rotate }}
      className="flex cursor-grabbing items-center gap-2 rounded-lg border border-foreground bg-foreground p-2 pr-3 text-background"
    >
      <span className="grid h-9 w-6 place-items-center"><GripVertical className="size-4" /></span>
      <StepBody step={step} index={index} label={label} inverted />
    </motion.div>
  )
}
