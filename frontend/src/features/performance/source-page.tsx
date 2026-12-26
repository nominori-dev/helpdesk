import { keepPreviousData, useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from '@tanstack/react-router'
import { ArrowLeft, CircleAlert, FileChartColumn, Gauge, Loader2, RefreshCw } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { EmptyState } from '@/components/empty-state'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import type { PerformanceData } from '@/lib/api/generated/model'
import { performanceCreateReport, usePerformanceMeasurements, usePerformanceSources } from '@/lib/api/generated/performance/performance'
import { formatDateTime } from '@/lib/format'
import { invalidatePerformance, usePerformanceError } from './errors'
import { SourceStatus } from './performance-page'
import { PerformanceView } from './performance-view'

const PRESETS = { '15m': 15, '1h': 60, '6h': 6 * 60, '24h': 24 * 60, '7d': 7 * 24 * 60 } as const
type Preset = keyof typeof PRESETS
type Choice = Preset | 'custom'

const last = (preset: Preset) => ({ from: Date.now() - PRESETS[preset] * 60_000, to: Date.now() })

/** Value of a datetime-local input: local time without a zone. */
const toInput = (ms: number) => new Date(ms - new Date(ms).getTimezoneOffset() * 60_000).toISOString().slice(0, 16)

/** What was measured for one application in a chosen period, and saving it as a report. */
export function PerformanceSourcePage({ id }: { id: number }) {
  const { t } = useTranslation(['performance', 'common'])
  const message = usePerformanceError()
  const source = usePerformanceSources({ query: { refetchInterval: 10_000 } }).data?.find((s) => s.sourceId === id)
  const [choice, setChoice] = useState<Choice>('1h')
  const [period, setPeriod] = useState(() => last('1h'))
  const [saving, setSaving] = useState(false)
  const result = usePerformanceMeasurements(id, period, { query: { placeholderData: keepPreviousData, retry: false } })
  const data = result.data

  const choose = (next: Choice) => {
    setChoice(next)
    if (next !== 'custom') setPeriod(last(next))
  }
  const setEdge = (edge: 'from' | 'to', value: string) => {
    const ms = new Date(value).getTime()
    if (Number.isFinite(ms)) setPeriod((p) => ({ ...p, [edge]: ms }))
  }

  return (
    <>
      <div className="mb-6 flex flex-wrap items-center gap-3">
        <Button asChild variant="ghost" size="icon" aria-label={t('performance:back')}><Link to="/telemetry/performance"><ArrowLeft /></Link></Button>
        <div className="min-w-0 grow basis-48">
          <h1 className="truncate text-xl font-semibold">{source?.name ?? `#${id}`}</h1>
          {source && <SourceStatus source={source} />}
        </div>
        <Button size="sm" disabled={!data?.summary.measuredMinutes || result.isError || result.isPlaceholderData} onClick={() => setSaving(true)}><FileChartColumn />{t('performance:create.open')}</Button>
      </div>
      <div className="mb-4 flex flex-wrap items-center gap-2">
        <Select value={choice} onValueChange={(v) => choose(v as Choice)}>
          <SelectTrigger className="h-8 w-44" aria-label={t('performance:period.label')}><SelectValue /></SelectTrigger>
          <SelectContent>
            {(Object.keys(PRESETS) as Preset[]).map((p) => <SelectItem key={p} value={p}>{t(`performance:period.${p}`)}</SelectItem>)}
            <SelectItem value="custom">{t('performance:period.custom')}</SelectItem>
          </SelectContent>
        </Select>
        {choice === 'custom' ? (
          <>
            <Input type="datetime-local" className="h-8 w-52" aria-label={t('performance:period.from')} value={toInput(period.from)} onChange={(e) => setEdge('from', e.target.value)} />
            <Input type="datetime-local" className="h-8 w-52" aria-label={t('performance:period.to')} value={toInput(period.to)} onChange={(e) => setEdge('to', e.target.value)} />
          </>
        ) : (
          <Button size="sm" variant="ghost" onClick={() => setPeriod(last(choice))}><RefreshCw />{t('performance:period.refresh')}</Button>
        )}
        {result.isFetching && <Loader2 className="size-4 animate-spin text-muted-foreground" />}
      </div>
      {result.isError ? (
        <p role="alert" className="flex items-center gap-2 rounded-lg border border-status-failed/40 bg-status-failed/10 px-3 py-2 text-[13px]">
          <CircleAlert className="size-4 shrink-0 text-status-failed" />{message(result.error)}
        </p>
      ) : !data ? (
        <Skeleton className="h-64 w-full rounded-xl" />
      ) : data.summary.measuredMinutes === 0 ? (
        <EmptyState icon={Gauge} title={t('performance:view.emptyTitle')} description={t('performance:view.emptyDescription')} />
      ) : (
        <PerformanceView data={data} baseline={data.previous} baselineLabel={t('performance:view.previous')} />
      )}
      {saving && data && <CreateReportDialog sourceId={id} name={source?.name ?? ''} data={data} onClose={() => setSaving(false)} />}
    </>
  )
}

function CreateReportDialog({ sourceId, name, data, onClose }: { sourceId: number; name: string; data: PerformanceData; onClose: () => void }) {
  const { t, i18n } = useTranslation(['performance', 'common'])
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const message = usePerformanceError()
  const date = (ms: number) => formatDateTime(new Date(ms).toISOString(), i18n.language)
  const [title, setTitle] = useState(`${name}, ${date(data.to)}`.slice(0, 150))
  const create = useMutation({
    mutationFn: () => performanceCreateReport({ sourceId, title: title.trim(), from: data.from, to: data.to }),
    onSuccess: (report) => {
      void invalidatePerformance(queryClient)
      void navigate({ to: '/telemetry/performance/reports/$id', params: { id: String(report.info.id) } })
    },
    onError: (e) => toast.error(message(e)),
  })

  return (
    <Dialog open onOpenChange={(o) => !o && !create.isPending && onClose()}>
      <DialogContent>
        <form className="grid gap-5" onSubmit={(e) => { e.preventDefault(); if (title.trim()) create.mutate() }}>
          <DialogHeader>
            <DialogTitle>{t('performance:create.title')}</DialogTitle>
            <DialogDescription>{t('performance:create.description', { from: date(data.from), to: date(data.to) })}</DialogDescription>
          </DialogHeader>
          <FormField id="report-title" label={t('performance:create.name')}>
            <Input id="report-title" value={title} maxLength={150} autoFocus onChange={(e) => setTitle(e.target.value)} />
          </FormField>
          <DialogFooter>
            <Button type="button" variant="outline" disabled={create.isPending} onClick={onClose}>{t('common:actions.cancel')}</Button>
            <Button type="submit" disabled={create.isPending || !title.trim()}>
              {create.isPending && <Loader2 className="animate-spin" />}
              {t('common:actions.create')}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
