import { closestCenter, DndContext, type DragEndEvent, KeyboardSensor, MouseSensor, TouchSensor, useSensor, useSensors } from '@dnd-kit/core'
import { arrayMove, SortableContext, sortableKeyboardCoordinates, useSortable, verticalListSortingStrategy } from '@dnd-kit/sortable'
import { CSS } from '@dnd-kit/utilities'
import { Eye, EyeOff, GripVertical, Lock } from 'lucide-react'
import { type ReactNode, useId } from 'react'
import { useTranslation } from 'react-i18next'
import { cn } from '@/lib/utils'

/** A labelled choice between a few values, all visible at once. */
export function Choice<T extends string>({ label, hint, value, options, onChange }: {
  label: string
  hint?: string
  value: T
  options: { value: T; label: string }[]
  onChange: (value: T) => void
}) {
  const id = useId()
  return (
    <div className="grid gap-1.5">
      <p id={id} className="text-[13px] font-medium">{label}</p>
      <div role="radiogroup" aria-labelledby={id} className="flex flex-wrap gap-1 rounded-lg bg-muted/60 p-1">
        {options.map((o) => (
          <button
            key={o.value}
            type="button"
            role="radio"
            aria-checked={value === o.value}
            onClick={() => onChange(o.value)}
            className="min-h-7 flex-1 rounded-md border border-transparent px-2 text-xs text-muted-foreground transition-colors outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring aria-checked:border-border aria-checked:bg-background aria-checked:text-foreground aria-checked:shadow-xs"
          >
            {o.label}
          </button>
        ))}
      </div>
      {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
    </div>
  )
}

export interface ArrangeItem<T extends string> {
  id: T
  label: string
  /** Always visible: shown with a lock instead of the eye. */
  fixed?: boolean
}

/** Drag (or use the keyboard) to reorder; the eye hides an item, and it stays in the list so it can be shown again. */
export function Arrange<T extends string>({ label, hint, items, hidden, onOrder, onHidden, extra }: {
  label: string
  hint?: string
  items: ArrangeItem<T>[]
  hidden: T[]
  /** Without it the items keep their order and only the eye is offered. */
  onOrder?: (order: T[]) => void
  onHidden: (hidden: T[]) => void
  extra?: (id: T) => ReactNode
}) {
  const id = useId()
  const sensors = useSensors(
    useSensor(MouseSensor, { activationConstraint: { distance: 4 } }),
    useSensor(TouchSensor, { activationConstraint: { delay: 120, tolerance: 6 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  )
  const ids = items.map((i) => i.id)
  // One item always stays visible; the backend checks the same.
  const lastVisible = items.filter((i) => !hidden.includes(i.id)).length <= 1
  const onDragEnd = ({ active, over }: DragEndEvent) => {
    if (over && active.id !== over.id) onOrder?.(arrayMove(ids, ids.indexOf(active.id as T), ids.indexOf(over.id as T)))
  }
  return (
    <div className="grid gap-1.5">
      <p id={id} className="text-[13px] font-medium">{label}</p>
      <DndContext sensors={sensors} collisionDetection={closestCenter} onDragEnd={onDragEnd}>
        <SortableContext items={ids} strategy={verticalListSortingStrategy}>
          <ul aria-labelledby={id} className="grid gap-1">
            {items.map((item) => (
              <Row
                key={item.id}
                item={item}
                sortable={!!onOrder}
                hidden={hidden.includes(item.id)}
                locked={!!item.fixed || (!hidden.includes(item.id) && lastVisible)}
                onToggle={() => onHidden(hidden.includes(item.id) ? hidden.filter((x) => x !== item.id) : [...hidden, item.id])}
                extra={extra?.(item.id)}
              />
            ))}
          </ul>
        </SortableContext>
      </DndContext>
      {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
    </div>
  )
}

function Row<T extends string>({ item, sortable, hidden, locked, onToggle, extra }: {
  item: ArrangeItem<T>
  sortable: boolean
  hidden: boolean
  locked: boolean
  onToggle: () => void
  extra?: ReactNode
}) {
  const { t } = useTranslation('layout')
  const { attributes, listeners, setNodeRef, setActivatorNodeRef, transform, transition, isDragging } = useSortable({ id: item.id, disabled: !sortable })
  return (
    <li
      ref={setNodeRef}
      style={{ transform: CSS.Translate.toString(transform), transition }}
      className={cn('flex min-h-8 items-center gap-1 rounded-md border bg-card pr-1 pl-2 text-[13px]', sortable && 'pl-0.5', isDragging && 'relative z-10 shadow-md', hidden && 'border-dashed bg-transparent')}
    >
      {sortable && (
        <button
          ref={setActivatorNodeRef}
          type="button"
          {...attributes}
          {...listeners}
          aria-label={t('reorder', { item: item.label })}
          className="grid h-7 w-6 shrink-0 cursor-grab touch-none place-items-center rounded text-muted-foreground outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring active:cursor-grabbing"
        >
          <GripVertical className="size-3.5" />
        </button>
      )}
      <span className={cn('min-w-0 flex-1 truncate', hidden && 'text-muted-foreground')}>{item.label}</span>
      {extra}
      <button
        type="button"
        role="switch"
        aria-checked={!hidden}
        aria-label={t('visible', { item: item.label })}
        title={locked ? t('alwaysVisible') : hidden ? t('show') : t('hide')}
        disabled={locked}
        onClick={onToggle}
        className="grid size-7 shrink-0 place-items-center rounded text-muted-foreground outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-40"
      >
        {locked ? <Lock className="size-3.5" /> : hidden ? <EyeOff className="size-3.5" /> : <Eye className="size-3.5" />}
      </button>
    </li>
  )
}
