import { CircleAlert, TriangleAlert } from 'lucide-react'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatValue, type Unit } from '@/features/telemetry/metrics'
import { TimeChart } from '@/features/telemetry/time-chart'
import type { PerformanceData, PerformancePoint, PerformanceSummary } from '@/lib/api/generated/model'
import { cn } from '@/lib/utils'
import { change, FIGURE_GROUPS, type Figure, findings } from './figures'

type SeriesKey = Exclude<keyof PerformancePoint, 'at'>

const CHARTS: { id: 'requests' | 'latency' | 'errors' | 'cpu' | 'heap' | 'gc' | 'threads' | 'db'; unit: Unit; series: SeriesKey[] }[] = [
  { id: 'latency', unit: 'seconds', series: ['latencyAvg', 'latencyP95'] },
  { id: 'requests', unit: 'perSecond', series: ['requestRate'] },
  { id: 'errors', unit: 'percent', series: ['errorRate'] },
  { id: 'cpu', unit: 'percent', series: ['cpu'] },
  { id: 'heap', unit: 'bytes', series: ['heap'] },
  { id: 'gc', unit: 'percent', series: ['gcShare'] },
  { id: 'threads', unit: 'number', series: ['threads'] },
  { id: 'db', unit: 'number', series: ['dbActive'] },
]

/** The figures of a period: what needs attention, key figures against a baseline, charts and slowest endpoints. */
export function PerformanceView({ data, baseline, baselineLabel }: {
  data: PerformanceData
  baseline?: PerformanceSummary | null
  baselineLabel: string
}) {
  const { t, i18n } = useTranslation(['performance'])
  const { summary } = data
  const attention = findings(summary, baseline)
  const format = (value: number | null | undefined, unit: Unit) => formatValue(value, unit, i18n.language)

  return (
    <div className="grid gap-6">
      {summary.measuredMinutes < summary.totalMinutes * 0.9 && (
        <p className="flex items-center gap-2 rounded-lg border border-status-warning/40 bg-status-warning/10 px-3 py-2 text-[13px]">
          <CircleAlert className="size-4 shrink-0 text-status-warning" />
          {t('performance:view.coverage', { measured: summary.measuredMinutes, total: summary.totalMinutes })}
        </p>
      )}
      <section aria-label={t('performance:view.attention')} className="rounded-xl border bg-card p-4">
        <h2 className="mb-2 text-[13px] font-medium">{t('performance:view.attention')}</h2>
        {attention.length === 0 ? (
          <p className="text-[13px] text-muted-foreground">{t('performance:view.nothing')}</p>
        ) : (
          <ul className="grid gap-1.5 text-[13px]">
            {attention.map((f) => (
              <li key={f.id} className="flex items-center gap-2">
                <TriangleAlert className="size-4 shrink-0 text-status-warning" />
                {t(`performance:finding.${f.id}`, { value: format(f.value, f.unit) })}
              </li>
            ))}
          </ul>
        )}
      </section>

      <div className="grid gap-4 lg:grid-cols-2">
        {(Object.keys(FIGURE_GROUPS) as (keyof typeof FIGURE_GROUPS)[]).map((group) => (
          <section key={group} className="min-w-0 rounded-xl border bg-card">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t(`performance:group.${group}`)}</TableHead>
                  <TableHead className="text-right">{t('performance:view.value')}</TableHead>
                  {baseline && <TableHead className="max-w-32 truncate text-right" title={baselineLabel}>{baselineLabel}</TableHead>}
                  {baseline && <TableHead className="text-right">{t('performance:view.change')}</TableHead>}
                </TableRow>
              </TableHeader>
              <TableBody>
                {(FIGURE_GROUPS[group] as readonly Figure[]).map((f) => {
                  const c = change(f, summary[f.key], baseline?.[f.key])
                  return (
                    <TableRow key={f.key}>
                      <TableCell className="whitespace-normal text-muted-foreground">{t(`performance:figure.${f.key}`)}</TableCell>
                      <TableCell className="text-right font-medium tabular-nums">
                        {format(summary[f.key], f.unit)}
                        <Limit figure={f} summary={summary} format={format} />
                      </TableCell>
                      {baseline && <TableCell className="text-right text-muted-foreground tabular-nums">{format(baseline[f.key], f.unit)}</TableCell>}
                      {baseline && (
                        <TableCell className={cn('text-right tabular-nums', c?.verdict === 'worse' ? 'text-status-failed' : c?.verdict === 'better' ? 'text-status-success' : 'text-muted-foreground')}>
                          {c ? new Intl.NumberFormat(i18n.language, { style: 'percent', maximumFractionDigits: 0, signDisplay: 'exceptZero' }).format(c.ratio) : '—'}
                        </TableCell>
                      )}
                    </TableRow>
                  )
                })}
              </TableBody>
            </Table>
            {group === 'latency' && summary.requests != null && summary.latencyP95 == null && (
              <p className="border-t px-4 py-2 text-xs text-muted-foreground">{t('performance:view.noPercentiles')}</p>
            )}
          </section>
        ))}
      </div>

      <Charts points={data.points} />

      {data.endpoints.length > 0 && (
        <section className="min-w-0 rounded-xl border bg-card">
          <h2 className="border-b px-4 py-2 text-[13px] font-medium">{t('performance:endpoints.title')}</h2>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t('performance:endpoints.endpoint')}</TableHead>
                <TableHead className="text-right">{t('performance:endpoints.requests')}</TableHead>
                <TableHead className="text-right">{t('performance:endpoints.errors')}</TableHead>
                <TableHead className="text-right">{t('performance:endpoints.average')}</TableHead>
                <TableHead className="text-right">{t('performance:endpoints.max')}</TableHead>
                <TableHead className="text-right">{t('performance:endpoints.share')}</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {data.endpoints.map((e) => (
                <TableRow key={`${e.method} ${e.uri}`}>
                  <TableCell className="font-mono text-xs">{e.uri === '*' ? t('performance:endpoints.other') : `${e.method} ${e.uri}`}</TableCell>
                  <TableCell className="text-right tabular-nums">{format(e.requests, 'number')}</TableCell>
                  <TableCell className={cn('text-right tabular-nums', e.errors > 0 && 'text-status-failed')}>{format(e.errors, 'number')}</TableCell>
                  <TableCell className="text-right tabular-nums">{format(e.latencyAvg, 'seconds')}</TableCell>
                  <TableCell className="text-right tabular-nums">{format(e.latencyMax, 'seconds')}</TableCell>
                  <TableCell className="text-right tabular-nums">{format(e.timeShare, 'percent')}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </section>
      )}
    </div>
  )
}

/** "of 256 MiB" next to heap and connection figures. */
function Limit({ figure, summary, format }: { figure: Figure; summary: PerformanceSummary; format: (v: number, unit: Unit) => string }) {
  const { t } = useTranslation(['performance'])
  const limit = figure.key === 'heapMax' ? summary.heapLimit : figure.key === 'dbActiveMax' ? summary.dbLimit : null
  if (limit == null) return null
  return <span className="ml-1 font-normal text-muted-foreground">{t('performance:view.ofLimit', { limit: format(limit, figure.unit) })}</span>
}

function Charts({ points }: { points: PerformancePoint[] }) {
  const { t, i18n } = useTranslation(['performance'])
  const charts = useMemo(() => {
    const x = points.map((p) => p.at / 1000)
    return CHARTS.map((c) => ({
      ...c,
      data: {
        x,
        series: c.series.map((key) => ({ name: t(`performance:series.${key}`), values: points.map((p) => p[key] ?? null) }))
          .filter((s) => s.values.some((v) => v !== null)),
      },
    })).filter((c) => c.data.series.length > 0)
  }, [points, t])

  return (
    <div className="grid gap-4 md:grid-cols-2">
      {charts.map((c) => (
        <section key={c.id} className="min-w-0 rounded-xl border bg-card">
          <h2 className="border-b px-4 py-2 text-[13px] font-medium">{t(`performance:chart.${c.id}`)}</h2>
          <div className="p-3"><TimeChart data={c.data} unit={c.unit} locale={i18n.language} /></div>
        </section>
      ))}
    </div>
  )
}
