import { useDndMonitor, useDraggable } from '@dnd-kit/core'
import { Bot, Puzzle } from 'lucide-react'
import { motion, useMotionValue, useSpring, useTransform, useVelocity } from 'motion/react'
import { memo } from 'react'
import { useTranslation } from 'react-i18next'
import { ReportStatusBadge, SeverityBadge } from '@/components/status'
import type { BoardSpecHiddenFieldsItem, ReportRow } from '@/lib/api/generated/model'
import { formatRelative } from '@/lib/format'
import { useLayoutSpec } from '@/lib/layout'
import { spring } from '@/lib/motion'
import { cn } from '@/lib/utils'

type CardField = BoardSpecHiddenFieldsItem

/** Card content, shared by the card in its column and the lifted copy under the pointer. The layout picks the fields. */
function CardBody({ card, inverted }: { card: ReportRow; inverted?: boolean }) {
  const { t, i18n } = useTranslation('common')
  const { hiddenFields } = useLayoutSpec().board
  const has = (field: CardField) => !hiddenFields.includes(field)
  return (
    <>
      <div className="flex items-start justify-between gap-2">
        <p className="line-clamp-2 font-medium leading-snug">{card.title}</p>
        {has('ID') && (
          <span className={cn('shrink-0 font-mono text-[11px]', inverted ? 'text-background/60' : 'text-muted-foreground')}>
            #{card.id}
          </span>
        )}
      </div>
      {(has('SEVERITY') || has('STATUS')) && (
        <div className="mt-3 flex flex-wrap items-center gap-2">
          {has('SEVERITY') && <SeverityBadge severity={card.severity} />}
          {has('STATUS') && <ReportStatusBadge status={card.status} />}
        </div>
      )}
      {card.createdByAgent && has('AGENT') && (
        <div
          title={`${t(`source.${card.source}`)}: ${card.createdByAgent}`}
          className={cn('mt-2 flex min-w-0 items-center gap-1.5 text-xs', inverted ? 'text-background/70' : 'text-muted-foreground')}
        >
          {card.source === 'PLUGIN' ? <Puzzle className="size-3.5 shrink-0" aria-label={t('source.PLUGIN')} /> : <Bot className="size-3.5 shrink-0" aria-label={t('source.AGENT')} />}
          <span className="truncate">{card.createdByAgent}</span>
        </div>
      )}
      {(has('PROJECT') || has('RECEIVED')) && (
        <div className={cn('mt-3 flex items-center justify-between gap-2 text-xs', inverted ? 'text-background/60' : 'text-muted-foreground')}>
          {has('PROJECT') && <span className="truncate">{card.project}</span>}
          {has('RECEIVED') && <span className="shrink-0 tabular-nums">{formatRelative(card.receivedAt, i18n.language)}</span>}
        </div>
      )}
    </>
  )
}

export const layoutIdFor = (id: number) => `board-card-${id}`

/**
 * A card in its column. While it is being dragged it stays behind as a dashed ghost marking where it came from;
 * otherwise it carries the shared layoutId, so on drop or cancel it flies from the pointer into its slot.
 */
export const BoardCard = memo(function BoardCard({ card, justDropped, onOpen }: {
  card: ReportRow
  justDropped: boolean
  onOpen: (id: number) => void
}) {
  const { attributes, listeners, setNodeRef, isDragging } = useDraggable({ id: card.id })

  if (isDragging) {
    return (
      <div ref={setNodeRef} className="rounded-lg border border-dashed border-foreground/20 bg-background/40 p-3 opacity-50">
        <div className="invisible">
          <CardBody card={card} />
        </div>
      </div>
    )
  }

  return (
    <motion.div
      ref={setNodeRef}
      layoutId={layoutIdFor(card.id)}
      layout
      transition={spring.settle}
      initial={false}
      exit={{ opacity: 0, scale: 0.96 }}
      {...attributes}
      {...listeners}
      onClick={() => onOpen(card.id)}
      onKeyDown={(e) => {
        // ⌘/Ctrl+Enter opens the report; plain Space/Enter picks the card up (dnd-kit keyboard sensor)
        if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) onOpen(card.id)
        else listeners?.onKeyDown?.(e)
      }}
      className={cn(
        'cursor-grab touch-manipulation rounded-lg border p-3 text-sm outline-none transition-colors duration-150 select-none',
        'hover:border-foreground/20 focus-visible:ring-2 focus-visible:ring-ring',
        justDropped ? 'border-foreground bg-foreground text-background' : 'bg-card',
      )}
    >
      <CardBody card={card} inverted={justDropped} />
    </motion.div>
  )
})

/**
 * The lifted card under the pointer (docs/development/frontend-design.md §4.1): scales up, gains a shadow, inverts its fill,
 * and tilts with horizontal velocity. Memoised so pointer moves never re-render it (no layout animation lag).
 */
export const LiftedCard = memo(function LiftedCard({ card }: { card: ReportRow }) {
  const x = useMotionValue(0)
  const velocity = useVelocity(x)
  const tilt = useTransform(velocity, [-1400, 0, 1400], [-3, 0, 3], { clamp: true })
  const rotate = useSpring(tilt, { stiffness: 300, damping: 28 })
  useDndMonitor({ onDragMove: (e) => x.set(e.delta.x) })

  return (
    <motion.div
      layoutId={layoutIdFor(card.id)}
      initial={{ scale: 1, boxShadow: '0 0 0 0 rgb(0 0 0 / 0)' }}
      animate={{ scale: 1.03, boxShadow: '0 22px 45px -14px rgb(0 0 0 / 0.45)' }}
      transition={spring.ui}
      style={{ rotate }}
      className="cursor-grabbing rounded-lg border border-foreground bg-foreground p-3 text-sm text-background"
    >
      <CardBody card={card} inverted />
    </motion.div>
  )
})
