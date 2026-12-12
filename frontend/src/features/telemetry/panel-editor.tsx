import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { type Aggregation, type ChartKind, labelNames, metricNames, newPanel, type PanelSpec, type Scrape, type Unit } from './metrics'

const AGGS: Aggregation[] = ['value', 'rate', 'avg', 'p50', 'p95', 'p99']
const UNITS: Unit[] = ['number', 'bytes', 'seconds', 'percent', 'perSecond']
const CHARTS: ChartKind[] = ['line', 'stat']
const NONE = '__none__'

/** Add or change a panel: metric (suggested from the latest scrape), aggregation, filter, grouping, unit, chart. */
export function PanelEditor({ panel, open, scrape, onOpenChange, onSave }: {
  panel: PanelSpec | null
  open: boolean
  scrape?: Scrape
  onOpenChange: (open: boolean) => void
  onSave: (panel: PanelSpec) => void
}) {
  const { t } = useTranslation(['telemetry', 'common'])
  const [draft, setDraft] = useState<PanelSpec>(newPanel())
  const [filter, setFilter] = useState('')

  useEffect(() => {
    if (!open) return
    const p = panel ?? newPanel()
    setDraft(p)
    setFilter(Object.entries(p.filter ?? {}).map(([k, v]) => `${k}=${v}`).join(', '))
  }, [open, panel])

  const metrics = useMemo(() => metricNames(scrape), [scrape])
  const labels = useMemo(() => labelNames(scrape, draft.metric), [scrape, draft.metric])
  const set = (patch: Partial<PanelSpec>) => setDraft((d) => ({ ...d, ...patch }))

  const submit = () => {
    const parsed = Object.fromEntries(
      filter.split(',').map((x) => x.trim()).filter((x) => x.includes('=')).map((x) => {
        const i = x.indexOf('=')
        return [x.slice(0, i).trim(), x.slice(i + 1).trim().replace(/^"|"$/g, '')]
      }),
    )
    onSave({ ...draft, metric: draft.metric.trim(), filter: Object.keys(parsed).length ? parsed : undefined })
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{panel ? t('telemetry:dashboard.editPanel') : t('telemetry:dashboard.addPanel')}</DialogTitle>
          <DialogDescription>{t('telemetry:editor.description')}</DialogDescription>
        </DialogHeader>
        <form id="panel-form" className="grid gap-4" noValidate onSubmit={(e) => { e.preventDefault(); if (draft.metric.trim()) submit() }}>
          <FormField id="panel-title" label={t('telemetry:editor.title')}>
            <Input id="panel-title" value={draft.title} placeholder={draft.metric} onChange={(e) => set({ title: e.target.value })} />
          </FormField>
          <FormField id="panel-metric" label={t('telemetry:editor.metric')} hint={metrics.length ? t('telemetry:editor.metricHint', { count: metrics.length }) : t('telemetry:editor.metricHintOffline')}>
            <Input id="panel-metric" list="panel-metrics" value={draft.metric} placeholder="http_server_requests_seconds" onChange={(e) => set({ metric: e.target.value })} />
          </FormField>
          <datalist id="panel-metrics">{metrics.map((m) => <option key={m} value={m} />)}</datalist>
          <div className="grid grid-cols-2 gap-3">
            <FormField id="panel-agg" label={t('telemetry:editor.aggregation')}>
              <Select value={draft.agg} onValueChange={(v) => set({ agg: v as Aggregation })}>
                <SelectTrigger id="panel-agg" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>{AGGS.map((a) => <SelectItem key={a} value={a}>{t(`telemetry:agg.${a}`)}</SelectItem>)}</SelectContent>
              </Select>
            </FormField>
            <FormField id="panel-by" label={t('telemetry:editor.groupBy')}>
              <Select value={draft.by ?? NONE} onValueChange={(v) => set({ by: v === NONE ? undefined : v })}>
                <SelectTrigger id="panel-by" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>
                  <SelectItem value={NONE}>{t('telemetry:editor.noGrouping')}</SelectItem>
                  {[...new Set([...labels, ...(draft.by ? [draft.by] : [])])].map((l) => <SelectItem key={l} value={l}>{l}</SelectItem>)}
                </SelectContent>
              </Select>
            </FormField>
            <FormField id="panel-unit" label={t('telemetry:editor.unit')}>
              <Select value={draft.unit} onValueChange={(v) => set({ unit: v as Unit })}>
                <SelectTrigger id="panel-unit" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>{UNITS.map((u) => <SelectItem key={u} value={u}>{t(`telemetry:unit.${u}`)}</SelectItem>)}</SelectContent>
              </Select>
            </FormField>
            <FormField id="panel-chart" label={t('telemetry:editor.chart')}>
              <Select value={draft.chart} onValueChange={(v) => set({ chart: v as ChartKind })}>
                <SelectTrigger id="panel-chart" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>{CHARTS.map((c) => <SelectItem key={c} value={c}>{t(`telemetry:chart.${c}`)}</SelectItem>)}</SelectContent>
              </Select>
            </FormField>
          </div>
          <FormField id="panel-filter" label={t('telemetry:editor.filter')} hint={labels.length ? t('telemetry:editor.filterLabels', { labels: labels.join(', ') }) : undefined}>
            <Input id="panel-filter" value={filter} placeholder="outcome=SERVER_ERROR, method=GET" onChange={(e) => setFilter(e.target.value)} />
          </FormField>
        </form>
        <DialogFooter>
          <Button variant="ghost" onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
          <Button type="submit" form="panel-form" disabled={!draft.metric.trim()}>{t('common:actions.save')}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
