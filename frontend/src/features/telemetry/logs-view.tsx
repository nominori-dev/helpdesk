import { ArrowDownToLine, Pause, Trash2 } from 'lucide-react'
import { Fragment, useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { cn } from '@/lib/utils'
import type { LogEntry } from './use-live-session'

const LEVELS = ['ERROR', 'WARN', 'INFO', 'DEBUG'] as const
/** Rendered rows; older matches stay in memory but off screen. */
const VISIBLE = 1000

const LEVEL_CLASS: Record<string, string> = {
  FATAL: 'text-status-failed',
  ERROR: 'text-status-failed',
  WARN: 'text-status-warning',
  INFO: 'text-status-processing',
  DEBUG: 'text-muted-foreground',
  TRACE: 'text-muted-foreground',
}

/** Live log tail: level filter, text search, follow/pause, clear. */
export function LogsView({ logs, onClear }: { logs: LogEntry[]; onClear: () => void }) {
  const { t, i18n } = useTranslation(['telemetry'])
  const [levels, setLevels] = useState<Set<string>>(new Set(LEVELS))
  const [query, setQuery] = useState('')
  const [follow, setFollow] = useState(true)
  const [expanded, setExpanded] = useState<number | null>(null)
  const box = useRef<HTMLDivElement>(null)

  const shown = useMemo(() => {
    const q = query.trim().toLowerCase()
    return logs.filter((l) => {
      const level = l.level === 'FATAL' ? 'ERROR' : l.level === 'TRACE' ? 'DEBUG' : l.level
      if (level && (LEVELS as readonly string[]).includes(level) && !levels.has(level)) return false
      return !q || l.text.toLowerCase().includes(q) || (l.service ?? '').toLowerCase().includes(q)
    }).slice(-VISIBLE)
  }, [logs, levels, query])

  useEffect(() => {
    if (follow && box.current) box.current.scrollTop = box.current.scrollHeight
  }, [shown, follow])

  const time = (at: number | null) => (at ? new Date(at).toLocaleTimeString(i18n.language, { hour12: false }) : '')

  return (
    <div className="grid gap-3">
      <div className="flex flex-wrap items-center gap-2">
        {LEVELS.map((l) => (
          <button
            key={l}
            type="button"
            aria-pressed={levels.has(l)}
            onClick={() => setLevels((prev) => { const next = new Set(prev); if (next.has(l)) next.delete(l); else next.add(l); return next })}
            className={cn('rounded-md border px-2 py-1 font-mono text-[11px] transition-opacity', LEVEL_CLASS[l], !levels.has(l) && 'opacity-40')}
          >
            {l}
          </button>
        ))}
        <Input className="h-8 max-w-xs flex-1" value={query} placeholder={t('telemetry:logs.search')} onChange={(e) => setQuery(e.target.value)} aria-label={t('telemetry:logs.search')} />
        <div className="ml-auto flex gap-1">
          <Button variant={follow ? 'secondary' : 'ghost'} size="sm" onClick={() => setFollow((f) => !f)}>
            {follow ? <ArrowDownToLine /> : <Pause />}
            {follow ? t('telemetry:logs.following') : t('telemetry:logs.paused')}
          </Button>
          <Button variant="ghost" size="sm" onClick={onClear}><Trash2 />{t('telemetry:logs.clear')}</Button>
        </div>
      </div>
      <div
        ref={box}
        onWheel={(e) => { if (e.deltaY < 0) setFollow(false) }}
        className="h-[60vh] overflow-auto rounded-xl border bg-card p-2 font-mono text-xs leading-5"
        role="log"
        aria-live="off"
      >
        {shown.length === 0 ? (
          <p className="p-6 text-center font-sans text-[13px] text-muted-foreground">{logs.length ? t('telemetry:logs.noMatch') : t('telemetry:logs.waiting')}</p>
        ) : shown.map((l) => (
          <div key={l.seq} className="rounded px-1 hover:bg-muted/50">
            <button type="button" className="flex w-full gap-2 text-left" onClick={() => setExpanded(expanded === l.seq ? null : l.seq)} disabled={!l.attributes}>
              {l.at && <span className="shrink-0 text-muted-foreground">{time(l.at)}</span>}
              {l.level && <span className={cn('w-11 shrink-0', LEVEL_CLASS[l.level])}>{l.level}</span>}
              {l.service && <span className="shrink-0 text-muted-foreground">[{l.service}]</span>}
              <span className="min-w-0 break-all whitespace-pre-wrap">{l.text}</span>
            </button>
            {expanded === l.seq && l.attributes && (
              <dl className="my-1 ml-6 grid grid-cols-[max-content_1fr] gap-x-3 text-muted-foreground">
                {Object.entries(l.attributes).map(([k, v]) => (
                  <Fragment key={k}><dt>{k}</dt><dd className="break-all">{v}</dd></Fragment>
                ))}
              </dl>
            )}
          </div>
        ))}
      </div>
    </div>
  )
}
