import { useDroppable } from '@dnd-kit/core'
import { AnimatePresence, motion } from 'motion/react'
import { Fragment } from 'react'
import { useTranslation } from 'react-i18next'
import type { BoardColumnDto } from '@/lib/api/generated/model'
import { spring } from '@/lib/motion'
import { cn } from '@/lib/utils'
import { BoardCard } from './board-card'

export function BoardColumn({ column, rows, placeholder, droppedId, onOpen }: {
  column: BoardColumnDto
  /** A full-width row with its cards in a grid, instead of a column. */
  rows: boolean
  /** Where the dragged card would land in this column, with its height; null when it would not. */
  placeholder: { index: number; height: number } | null
  droppedId: number | null
  onOpen: (id: number) => void
}) {
  const { t } = useTranslation(['board', 'common'])
  const { setNodeRef, isOver } = useDroppable({ id: column.status })
  const count = column.items.length

  const slot = (
    <motion.div
      key="placeholder"
      initial={{ height: 0, opacity: 0 }}
      animate={{ height: placeholder?.height ?? 0, opacity: 1 }}
      exit={{ height: 0, opacity: 0 }}
      transition={spring.layout}
      className="rounded-lg border border-dashed border-foreground/30 bg-foreground/[0.03]"
    />
  )

  return (
    <section
      ref={setNodeRef}
      aria-label={t(`common:workflowStatus.${column.status}`)}
      className={cn(
        'flex min-w-0 flex-col rounded-xl border p-2 transition-colors duration-200',
        rows ? 'min-h-24' : 'min-h-[28rem]',
        isOver ? 'border-foreground/25 bg-accent/70' : 'border-transparent bg-muted/40',
      )}
    >
      <header className="flex items-center justify-between px-2 pt-1 pb-3">
        <h2 className="text-[13px] font-medium">{t(`common:workflowStatus.${column.status}`)}</h2>
        <AnimatePresence mode="popLayout" initial={false}>
          <motion.span
            key={count}
            initial={{ opacity: 0, y: 6 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -6 }}
            transition={spring.ui}
            className="rounded-full border bg-background px-2 text-xs text-muted-foreground tabular-nums"
          >
            {count}
          </motion.span>
        </AnimatePresence>
      </header>

      <div className={rows ? 'grid flex-1 grid-cols-[repeat(auto-fill,minmax(min(100%,15rem),1fr))] content-start gap-2' : 'flex flex-1 flex-col gap-2'}>
        <AnimatePresence initial={false}>
          {column.items.map((card, i) => (
            <Fragment key={card.id}>
              {placeholder?.index === i && slot}
              <BoardCard card={card} justDropped={droppedId === card.id} onOpen={onOpen} />
            </Fragment>
          ))}
          {placeholder && placeholder.index >= column.items.length && slot}
        </AnimatePresence>
        {count === 0 && !placeholder && (
          <div className="col-span-full grid min-h-14 flex-1 place-items-center rounded-lg border border-dashed text-xs text-muted-foreground">
            {t('board:emptyColumn')}
          </div>
        )}
      </div>
    </section>
  )
}
