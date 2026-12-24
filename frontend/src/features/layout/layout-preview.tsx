import type { LayoutSpec } from '@/lib/api/generated/model'
import { shown } from '@/lib/layout'
import { cn } from '@/lib/utils'

const bar = 'rounded-full bg-foreground/20'
const box = 'border border-foreground/15 bg-foreground/5'

/** A small drawing of a layout: its navigation, width, spacing, corners and start page. */
export function LayoutPreview({ spec }: { spec: LayoutSpec }) {
  const { nav, width, density, corners, startPage } = spec.shell
  const gap = { COMPACT: 'gap-0.5', COMFORTABLE: 'gap-1', SPACIOUS: 'gap-1.5' }[density]
  const radius = { SHARP: 'rounded-none', ROUNDED: 'rounded-xs', SOFT: 'rounded-sm' }[corners]
  const rows = { COMPACT: 7, COMFORTABLE: 5, SPACIOUS: 4 }[density]
  const tabs = Math.min(5, shown(spec.pages).length)
  const cards = (n: number, className?: string) => Array.from({ length: n }, (_, i) => <span key={i} className={cn(box, radius, 'min-h-2 flex-1', className)} />)

  return (
    <div aria-hidden className="flex h-24 overflow-hidden bg-background">
      {nav !== 'TOP' && (
        <div className={cn('flex shrink-0 flex-col gap-1.5 border-r p-1.5', nav === 'SIDE' ? 'w-9' : 'w-4')}>
          <span className="mb-1 size-1.5 rounded-xs bg-foreground/50" />
          {Array.from({ length: tabs }, (_, i) => <span key={i} className={cn(bar, nav === 'SIDE' ? 'h-1 w-full' : 'size-1', i === 0 && 'bg-brand')} />)}
        </div>
      )}
      <div className="flex min-w-0 flex-1 flex-col">
        {nav === 'TOP' && (
          <div className="flex gap-1.5 border-b px-2 py-1.5">
            {Array.from({ length: tabs }, (_, i) => <span key={i} className={cn(bar, 'h-1 w-4', i === 0 && 'bg-brand')} />)}
          </div>
        )}
        <div className={cn('mx-auto flex min-h-0 w-full flex-1 flex-col p-2', gap, { NORMAL: 'max-w-[76%]', WIDE: 'max-w-[90%]', FULL: 'max-w-none' }[width])}>
          <span className="h-1.5 w-8 shrink-0 rounded-full bg-foreground/40" />
          {startPage === 'BOARD' ? (
            <div className={cn('flex min-h-0 flex-1', gap, spec.board.view === 'ROWS' && 'flex-col')}>
              {shown(spec.board).map((s, i) => (
                <div key={s} className={cn('flex flex-1 bg-foreground/5 p-0.5', gap, radius, spec.board.view === 'COLUMNS' && 'flex-col')}>{cards(3 - (i % 2), 'max-h-4')}</div>
              ))}
            </div>
          ) : (
            <div className={cn('flex min-h-0 flex-1', gap)}>
              {spec.reports.filters === 'SIDE' && <div className={cn('flex w-1/5 flex-col', gap)}>{Array.from({ length: 4 }, (_, i) => <span key={i} className={cn(box, radius, 'h-2')} />)}</div>}
              {spec.reports.view === 'CARDS' ? (
                <div className={cn('grid min-w-0 flex-1 grid-cols-3', gap)}>{cards(6)}</div>
              ) : (
                <div className={cn('flex min-w-0 flex-1 flex-col justify-evenly border border-foreground/15 px-1', radius)}>
                  {Array.from({ length: rows }, (_, i) => <span key={i} className={cn(bar, 'h-0.5 w-full')} />)}
                </div>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
