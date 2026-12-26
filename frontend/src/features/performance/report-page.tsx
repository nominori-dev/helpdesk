import { Link } from '@tanstack/react-router'
import { ArrowLeft, Gauge, SearchX } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/empty-state'
import { Button } from '@/components/ui/button'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { usePerformanceReport, usePerformanceReports, usePerformanceSources } from '@/lib/api/generated/performance/performance'
import { formatDateTime } from '@/lib/format'
import { usePerformanceError } from './errors'
import { PerformanceView } from './performance-view'

const PREVIOUS = 'previous'

/** A saved report, compared with the period before it or with another report of the same application. */
export function PerformanceReportPage({ id }: { id: number }) {
  const { t, i18n } = useTranslation(['performance', 'common'])
  const message = usePerformanceError()
  // The period is over, so the figures do not change until Prometheus deletes them.
  const report = usePerformanceReport(id, { query: { staleTime: 5 * 60_000, retry: false } })
  const sources = usePerformanceSources()
  const all = usePerformanceReports()
  const [compare, setCompare] = useState(PREVIOUS)
  const other = usePerformanceReport(Number(compare), { query: { enabled: compare !== PREVIOUS, staleTime: 5 * 60_000 } })
  const back = <Button asChild size="sm" variant="outline"><Link to="/telemetry/performance">{t('performance:back')}</Link></Button>

  if (report.isError) return <EmptyState icon={SearchX} title={t('performance:reports.notShown')} description={message(report.error)} action={back} />
  if (!report.data) return <Skeleton className="h-64 w-full rounded-xl" />
  const { info, data } = report.data
  const date = (ms: number) => formatDateTime(new Date(ms).toISOString(), i18n.language)
  const others = (all.data ?? []).filter((r) => r.sourceId === info.sourceId && r.id !== id)
  const previous = compare === PREVIOUS

  return (
    <>
      <div className="mb-6 flex flex-wrap items-center gap-3">
        <Button asChild variant="ghost" size="icon" aria-label={t('performance:back')}><Link to="/telemetry/performance"><ArrowLeft /></Link></Button>
        <div className="min-w-0 grow basis-48">
          <h1 className="truncate text-xl font-semibold">{info.title}</h1>
          <p className="text-[13px] text-muted-foreground">
            {sources.data?.find((s) => s.sourceId === info.sourceId)?.name ?? `#${info.sourceId}`} · {date(info.from)} – {date(info.to)} · {info.createdBy}
          </p>
        </div>
        <Select value={compare} onValueChange={setCompare}>
          <SelectTrigger className="h-8 w-60" aria-label={t('performance:view.compare')}><SelectValue /></SelectTrigger>
          <SelectContent>
            <SelectItem value={PREVIOUS}>{t('performance:view.previous')}</SelectItem>
            {others.map((r) => <SelectItem key={r.id} value={String(r.id)}>{r.title}</SelectItem>)}
          </SelectContent>
        </Select>
      </div>
      {data.summary.measuredMinutes === 0 ? (
        <EmptyState icon={Gauge} title={t('performance:reports.expiredTitle')} description={t('performance:reports.expiredDescription')} />
      ) : (
        <PerformanceView
          data={data}
          baseline={previous ? data.previous : other.data?.data.summary.measuredMinutes ? other.data.data.summary : null}
          baselineLabel={previous ? t('performance:view.previous') : other.data?.info.title ?? ''}
        />
      )}
    </>
  )
}
