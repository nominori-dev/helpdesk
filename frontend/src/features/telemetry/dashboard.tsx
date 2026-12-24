import { Pencil, Plus, RotateCcw, Trash2 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { useLayoutSpec } from '@/lib/layout'
import { cn } from '@/lib/utils'
import { type Dashboard, evaluate, formatValue, type PanelSpec, type Scrape, springPresets } from './metrics'
import { PanelEditor } from './panel-editor'
import { type ChartData, TimeChart } from './time-chart'

/** Charts per row by the layout's chart size, fewer on smaller screens. */
const CHART_GRID = { SMALL: 'sm:grid-cols-2 lg:grid-cols-3 2xl:grid-cols-4', MEDIUM: 'md:grid-cols-2 xl:grid-cols-3', LARGE: 'lg:grid-cols-2' } as const

/** Preset and custom panels over the session's rolling window of scrapes. */
export function DashboardView({ dashboard, scrapes, kind, onChange }: {
  dashboard: Dashboard
  scrapes: Scrape[]
  kind: string
  onChange: (next: Dashboard) => void
}) {
  const { t } = useTranslation(['telemetry'])
  const [editing, setEditing] = useState<PanelSpec | 'new' | null>(null)
  const { charts } = useLayoutSpec().telemetry
  const latest = scrapes[scrapes.length - 1]

  const save = (panel: PanelSpec) => {
    const exists = dashboard.panels.some((p) => p.id === panel.id)
    onChange({ ...dashboard, panels: exists ? dashboard.panels.map((p) => (p.id === panel.id ? panel : p)) : [...dashboard.panels, panel] })
    setEditing(null)
  }

  return (
    <div className="grid gap-4">
      <div className="flex flex-wrap items-center justify-end gap-2">
        {kind === 'SPRING_ACTUATOR' && (
          <Button variant="ghost" size="sm" onClick={() => onChange({ ...dashboard, panels: springPresets() })}>
            <RotateCcw />
            {t('telemetry:dashboard.resetPresets')}
          </Button>
        )}
        <Button variant="outline" size="sm" onClick={() => setEditing('new')}>
          <Plus />
          {t('telemetry:dashboard.addPanel')}
        </Button>
      </div>
      {dashboard.panels.length === 0 ? (
        <p className="rounded-xl border border-dashed p-8 text-center text-[13px] text-muted-foreground">{t('telemetry:dashboard.empty')}</p>
      ) : (
        <div className={cn('grid gap-4', CHART_GRID[charts])}>
          {dashboard.panels.map((p) => (
            <Panel
              key={p.id}
              panel={p}
              scrapes={scrapes}
              onEdit={() => setEditing(p)}
              onRemove={() => onChange({ ...dashboard, panels: dashboard.panels.filter((x) => x.id !== p.id) })}
            />
          ))}
        </div>
      )}
      <PanelEditor panel={editing === 'new' ? null : editing} open={editing !== null} scrape={latest} onOpenChange={(o) => !o && setEditing(null)} onSave={save} />
    </div>
  )
}

function Panel({ panel, scrapes, onEdit, onRemove }: { panel: PanelSpec; scrapes: Scrape[]; onEdit: () => void; onRemove: () => void }) {
  const { t, i18n } = useTranslation(['telemetry'])
  const data = useMemo(() => series(panel, scrapes), [panel, scrapes])
  const last = data.series.map((s) => s.values[s.values.length - 1] ?? null)
  const hasData = data.series.some((s) => s.values.some((v) => v !== null))

  return (
    <section className="group min-w-0 rounded-xl border bg-card">
      <header className="flex items-center gap-2 border-b px-4 py-2">
        <h3 className="min-w-0 flex-1 truncate text-[13px] font-medium" title={panel.metric}>{panel.title || panel.metric}</h3>
        <div className="flex opacity-0 transition-opacity group-focus-within:opacity-100 group-hover:opacity-100">
          <Button variant="ghost" size="icon" className="size-7" aria-label={t('telemetry:dashboard.editPanel')} onClick={onEdit}><Pencil /></Button>
          <Button variant="ghost" size="icon" className="size-7" aria-label={t('telemetry:dashboard.removePanel')} onClick={onRemove}><Trash2 /></Button>
        </div>
      </header>
      <div className="p-3">
        {!hasData ? (
          <p className="flex h-[160px] items-center justify-center text-center text-xs text-muted-foreground">
            {scrapes.length < 2 && panel.agg !== 'value' ? t('telemetry:dashboard.waiting') : t('telemetry:dashboard.noData')}
          </p>
        ) : panel.chart === 'stat' ? (
          <div className="flex h-[160px] flex-col items-center justify-center gap-1">
            {data.series.slice(0, 4).map((s, i) => (
              <p key={s.name} className="text-center">
                <span className="text-3xl font-semibold tabular-nums">{formatValue(last[i], panel.unit, i18n.language)}</span>
                {data.series.length > 1 && <span className="ml-2 text-xs text-muted-foreground">{s.name}</span>}
              </p>
            ))}
          </div>
        ) : (
          <TimeChart data={data} unit={panel.unit} locale={i18n.language} />
        )}
      </div>
    </section>
  )
}

/** At most this many series per panel (the largest by latest value); the rest would be unreadable anyway. */
const MAX_SERIES = 8

function series(panel: PanelSpec, scrapes: Scrape[]): ChartData {
  const points = scrapes.map((s, i) => evaluate(panel, scrapes[i - 1], s))
  const names = new Set<string>()
  points.forEach((p) => Object.keys(p).forEach((k) => names.add(k)))
  const latest = points[points.length - 1] ?? {}
  const top = [...names].sort((a, b) => (latest[b] ?? -Infinity) - (latest[a] ?? -Infinity)).slice(0, MAX_SERIES)
  return {
    x: scrapes.map((s) => s.at / 1000),
    series: top.sort().map((name) => ({ name, values: points.map((p) => p[name] ?? null) })),
  }
}
