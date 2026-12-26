import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { CircleAlert, FileChartColumn, Gauge, SearchX, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { EmptyState } from '@/components/empty-state'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { Switch } from '@/components/ui/switch'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { MonitoringDialog } from '@/features/telemetry/monitoring-dialog'
import { TelemetryTabs } from '@/features/telemetry/telemetry-tabs'
import type { PerformanceReportInfo, PerformanceSourceDto } from '@/lib/api/generated/model'
import {
  performanceDeleteReport, performanceSetMeasuring, usePerformanceReports, usePerformanceSources, usePerformanceStatus,
} from '@/lib/api/generated/performance/performance'
import { useTelemetryList } from '@/lib/api/generated/telemetry/telemetry'
import { formatDateTime, formatRelative } from '@/lib/format'
import { invalidatePerformance, usePerformanceError } from './errors'

/** Measured applications and saved reports (ADR-0014, admins only). */
export function PerformancePage() {
  const { t } = useTranslation(['performance', 'telemetry', 'common'])
  const status = usePerformanceStatus({ query: { refetchInterval: 30_000 } })

  return (
    <>
      <PageHeader title={t('telemetry:title')} description={t('performance:description')} />
      <TelemetryTabs value="performance" />
      {status.isError ? (
        <EmptyState icon={SearchX} title={t('common:state.error')} description={t('common:state.errorDescription')} action={<Button size="sm" variant="outline" onClick={() => void status.refetch()}>{t('common:actions.retry')}</Button>} />
      ) : !status.data ? (
        <Skeleton className="h-40 rounded-xl" />
      ) : !status.data.enabled ? (
        <EmptyState icon={Gauge} title={t('performance:disabled.title')} description={t('performance:disabled.description')} />
      ) : (
        <div className="grid grid-cols-1 gap-8">
          {!status.data.prometheusReady && (
            <p role="alert" className="flex items-center gap-2 rounded-lg border border-status-failed/40 bg-status-failed/10 px-3 py-2 text-[13px]">
              <CircleAlert className="size-4 shrink-0 text-status-failed" />
              {t('performance:prometheusDown')}
            </p>
          )}
          <Sources />
          <Reports />
        </div>
      )}
    </>
  )
}

function Sources() {
  const { t } = useTranslation(['performance'])
  const queryClient = useQueryClient()
  const message = usePerformanceError()
  const sources = usePerformanceSources({ query: { refetchInterval: 10_000 } })
  const telemetry = useTelemetryList()
  const [access, setAccess] = useState<number | null>(null)
  const toggle = useMutation({
    mutationFn: ({ id, enabled }: { id: number; enabled: boolean }) => performanceSetMeasuring(id, { enabled }),
    onSettled: () => invalidatePerformance(queryClient),
    onError: (e) => toast.error(message(e)),
  })

  return (
    <section>
      <h2 className="mb-3 font-medium">{t('performance:sources.title')}</h2>
      {!sources.data ? <Skeleton className="h-24 rounded-xl" /> : sources.data.length === 0 ? (
        <EmptyState icon={Gauge} title={t('performance:sources.emptyTitle')} description={t('performance:sources.emptyDescription')} action={<Button asChild size="sm" variant="outline"><Link to="/telemetry">{t('performance:tabs.sources')}</Link></Button>} />
      ) : (
        <ul className="divide-y rounded-xl border bg-card">
          {sources.data.map((s) => (
            <li key={s.sourceId} className="flex flex-wrap items-center gap-x-4 gap-y-2 p-4">
              <div className="min-w-0 flex-1">
                <Link to="/telemetry/performance/$id" params={{ id: String(s.sourceId) }} className="block truncate font-medium hover:underline">{s.name}</Link>
                <SourceStatus source={s} onAccess={() => setAccess(s.sourceId)} />
              </div>
              <Switch
                checked={s.measuring}
                disabled={!s.measuring && !s.supported || toggle.isPending}
                aria-label={t('performance:sources.measure', { name: s.name })}
                onCheckedChange={(enabled) => toggle.mutate({ id: s.sourceId, enabled })}
              />
            </li>
          ))}
        </ul>
      )}
      <MonitoringDialog source={telemetry.data?.find((s) => s.id === access) ?? null} onClose={() => setAccess(null)} />
    </section>
  )
}

/** Without a reading for this long, Prometheus does not ask any more. */
const STALE_MS = 2 * 60_000

export function SourceStatus({ source: s, onAccess }: { source: PerformanceSourceDto; onAccess?: () => void }) {
  const { t, i18n } = useTranslation(['performance'])
  if (!s.supported) return <p className="text-xs text-muted-foreground">{t('performance:sources.unsupported')}</p>
  if (!s.measuring) return <p className="text-xs text-muted-foreground">{t('performance:sources.off')}</p>
  if (s.problem) {
    return (
      <p role="alert" className="text-xs text-status-failed">
        {t(`performance:problem.${s.problem}`)} {s.problemDetail && `(${s.problemDetail})`}
        {onAccess && (s.problem === 'UNAUTHORIZED' || s.problem === 'CREDENTIAL_UNREADABLE') && (
          <Button variant="link" size="sm" className="h-auto px-1.5 py-0 text-xs" onClick={onAccess}>{t('performance:sources.checkAccess')}</Button>
        )}
      </p>
    )
  }
  const last = s.lastSuccessAt
  const waiting = !last && Date.now() - (s.startedAt ?? 0) < STALE_MS
  if (waiting) return <p className="text-xs text-muted-foreground">{t('performance:sources.waiting')}</p>
  if (!last || Date.now() - last > STALE_MS) return <p role="alert" className="text-xs text-status-warning">{t('performance:sources.stale')}</p>
  return <p className="text-xs text-muted-foreground">{t('performance:sources.on', { time: formatRelative(new Date(last).toISOString(), i18n.language) })}</p>
}

function Reports() {
  const { t, i18n } = useTranslation(['performance', 'common'])
  const queryClient = useQueryClient()
  const reports = usePerformanceReports()
  const sources = usePerformanceSources()
  const [deleting, setDeleting] = useState<PerformanceReportInfo | null>(null)
  const date = (ms: number) => formatDateTime(new Date(ms).toISOString(), i18n.language)

  return (
    <section>
      <h2 className="mb-3 font-medium">{t('performance:reports.title')}</h2>
      {!reports.data ? <Skeleton className="h-24 rounded-xl" /> : reports.data.length === 0 ? (
        <EmptyState icon={FileChartColumn} title={t('performance:reports.emptyTitle')} description={t('performance:reports.emptyDescription')} />
      ) : (
        <div className="rounded-xl border bg-card">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t('performance:reports.name')}</TableHead>
                <TableHead>{t('performance:reports.application')}</TableHead>
                <TableHead>{t('performance:reports.period')}</TableHead>
                <TableHead>{t('performance:reports.created')}</TableHead>
                <TableHead />
              </TableRow>
            </TableHeader>
            <TableBody>
              {reports.data.map((r) => (
                <TableRow key={r.id}>
                  <TableCell className="max-w-64 truncate"><Link to="/telemetry/performance/reports/$id" params={{ id: String(r.id) }} className="font-medium hover:underline">{r.title}</Link></TableCell>
                  <TableCell>{sources.data?.find((s) => s.sourceId === r.sourceId)?.name ?? `#${r.sourceId}`}</TableCell>
                  <TableCell className="text-muted-foreground">{date(r.from)} – {date(r.to)}</TableCell>
                  <TableCell className="text-muted-foreground">{date(r.createdAt)} · {r.createdBy}</TableCell>
                  <TableCell className="text-right">
                    <Button variant="ghost" size="icon" className="size-7" aria-label={t('performance:reports.delete', { title: r.title })} onClick={() => setDeleting(r)}><Trash2 /></Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}
      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={t('performance:reports.deleteTitle', { title: deleting?.title ?? '' })}
        description={t('performance:reports.deleteDescription')}
        confirmLabel={t('common:actions.delete')}
        onConfirm={async () => {
          await performanceDeleteReport(deleting!.id)
          void invalidatePerformance(queryClient)
        }}
      />
    </section>
  )
}
