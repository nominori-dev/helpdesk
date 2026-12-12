import { useMutation } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { ArrowLeft, CircleAlert, Loader2, Play, Plus, SearchX, Square } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { EmptyState } from '@/components/empty-state'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { UnderlineTabs } from '@/components/underline-tabs'
import { useVault } from '@/features/vault/use-vault'
import { VaultGate } from '@/features/vault/vault-gate'
import { errorMessage } from '@/lib/api/errors'
import type { TelemetrySourceDto } from '@/lib/api/generated/model'
import { telemetrySaveDashboard, useTelemetryGet } from '@/lib/api/generated/telemetry/telemetry'
import { cn } from '@/lib/utils'
import { DashboardView } from './dashboard'
import { LogsView } from './logs-view'
import { type Dashboard, parseDashboard } from './metrics'
import { useLiveSession } from './use-live-session'

const NO_TOKEN = '__none__'

/** Live view of one source: preset/custom charts and the log tail, for as long as the page stays open. */
export function TelemetryLivePage({ id }: { id: number }) {
  const { t } = useTranslation(['telemetry', 'common'])
  const source = useTelemetryGet(id)

  if (source.isError) {
    return <EmptyState icon={SearchX} title={t('telemetry:live.notFound')} description={t('common:state.errorDescription')} action={<Button asChild size="sm" variant="outline"><Link to="/telemetry">{t('telemetry:live.back')}</Link></Button>} />
  }
  if (!source.data) return <Skeleton className="h-64 w-full rounded-xl" />
  return (
    <>
      <div className="mb-6 flex items-center gap-3">
        <Button asChild variant="ghost" size="icon" aria-label={t('telemetry:live.back')}><Link to="/telemetry"><ArrowLeft /></Link></Button>
        <div className="min-w-0">
          <h1 className="truncate text-xl font-semibold">{source.data.name}</h1>
          <p className="truncate text-[13px] text-muted-foreground">{t(`telemetry:kind.${source.data.kind}`)} · {source.data.baseUrl ?? source.data.serviceName ?? t('telemetry:sources.allServices')}</p>
        </div>
      </div>
      <VaultGate purpose={t('telemetry:live.vaultPurpose')}>
        <Live source={source.data} />
      </VaultGate>
    </>
  )
}

function Live({ source }: { source: TelemetrySourceDto }) {
  const { t } = useTranslation(['telemetry', 'common'])
  const { vault, state } = useVault()
  const live = useLiveSession(source.id)
  const pulled = source.kind !== 'OTLP_PUSH'
  const tokens = state.entries.filter((e) => e.kind === 'telemetry-token' && e.info.sourceId === String(source.id))
  const [tokenId, setTokenId] = useState<string>(tokens[0]?.id ?? NO_TOKEN)
  const [adding, setAdding] = useState(false)
  const [newToken, setNewToken] = useState('')
  const [tab, setTab] = useState<'dashboard' | 'logs'>(pulled ? 'dashboard' : 'logs')
  const [dashboard, setDashboard] = useState<Dashboard>(() => parseDashboard(source.dashboard, source.kind))

  useEffect(() => { if (tokenId === NO_TOKEN && tokens[0]) setTokenId(tokens[0].id) }, [tokens, tokenId])
  useEffect(() => vault?.onLock(live.stop), [vault, live.stop])

  const start = useMutation({
    mutationFn: async () => live.start(tokenId === NO_TOKEN ? null : await vault!.secret(tokenId)),
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  const addToken = async () => {
    if (!vault || !newToken.trim()) return
    const entry = await vault.addSecret('telemetry-token', source.name, newToken.trim(), { sourceId: String(source.id) })
    setTokenId(entry)
    setNewToken('')
    setAdding(false)
  }

  const changeDashboard = (next: Dashboard) => {
    setDashboard(next)
    telemetrySaveDashboard(source.id, { dashboard: JSON.stringify(next) }).catch((e) => toast.error(errorMessage(e, t('common:state.error'))))
  }

  const running = live.status === 'live' || live.status === 'connecting'
  const tabs = useMemo(() => [
    ...(pulled ? [{ value: 'dashboard' as const, label: t('telemetry:live.dashboard') }] : []),
    ...(source.kind !== 'PROMETHEUS' ? [{ value: 'logs' as const, label: t('telemetry:live.logs') }] : []),
  ], [pulled, source.kind, t])

  return (
    <div className="grid gap-4">
      <div className="flex flex-wrap items-center gap-2 rounded-xl border bg-card p-3">
        <StatusBadge status={live.status} />
        {live.health && <Badge variant="outline" className={cn(live.health === 'UP' ? 'text-status-success' : 'text-status-failed')}>{t('telemetry:live.health', { status: live.health })}</Badge>}
        <div className="ml-auto flex flex-wrap items-center gap-2">
          {adding ? (
            <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); void addToken() }}>
              <Input className="h-8 w-56" type="password" autoFocus value={newToken} placeholder={t('telemetry:live.tokenPlaceholder')} onChange={(e) => setNewToken(e.target.value)} aria-label={t('telemetry:live.token')} />
              <Button size="sm" type="submit" disabled={!newToken.trim()}>{t('common:actions.save')}</Button>
              <Button size="sm" type="button" variant="ghost" onClick={() => setAdding(false)}>{t('common:actions.cancel')}</Button>
            </form>
          ) : (
            <>
              <Select value={tokenId} onValueChange={setTokenId} disabled={running}>
                <SelectTrigger className="h-8 w-56" aria-label={t('telemetry:live.token')}><SelectValue /></SelectTrigger>
                <SelectContent>
                  {pulled && <SelectItem value={NO_TOKEN}>{t('telemetry:live.noToken')}</SelectItem>}
                  {tokens.map((e) => <SelectItem key={e.id} value={e.id}>{e.label}</SelectItem>)}
                </SelectContent>
              </Select>
              <Button size="sm" variant="ghost" disabled={running} onClick={() => setAdding(true)}><Plus />{t('telemetry:live.addToken')}</Button>
            </>
          )}
          {running ? (
            <Button size="sm" variant="outline" onClick={live.stop}><Square />{t('telemetry:live.stop')}</Button>
          ) : (
            <Button size="sm" disabled={start.isPending || (!pulled && tokenId === NO_TOKEN)} onClick={() => start.mutate()}>
              {start.isPending ? <Loader2 className="animate-spin" /> : <Play />}
              {t('telemetry:live.start')}
            </Button>
          )}
        </div>
      </div>
      {Object.entries(live.errors).map(([part, message]) => (
        <p key={part} role="alert" className="flex items-center gap-2 rounded-lg border border-status-failed/40 bg-status-failed/10 px-3 py-2 text-[13px]">
          <CircleAlert className="size-4 shrink-0 text-status-failed" />
          {t('telemetry:live.scrapeError', { part: t(`telemetry:part.${part}`, { defaultValue: part }), message })}
        </p>
      ))}
      {!pulled && <OtlpHelp />}
      {tabs.length > 1 && <UnderlineTabs value={tab} onChange={setTab} tabs={tabs} className="mb-0" />}
      {tab === 'dashboard' && pulled ? (
        <DashboardView dashboard={dashboard} scrapes={live.scrapes} kind={source.kind} onChange={changeDashboard} />
      ) : (
        <LogsView logs={live.logs} onClear={live.clearLogs} />
      )}
      <p className="text-xs text-muted-foreground">{t('telemetry:live.nothingStored')}</p>
    </div>
  )
}

function StatusBadge({ status }: { status: ReturnType<typeof useLiveSession>['status'] }) {
  const { t } = useTranslation(['telemetry'])
  return (
    <span className="flex items-center gap-2 text-[13px]">
      <span className={cn('size-2 rounded-full', status === 'live' ? 'animate-pulse bg-status-success' : status === 'connecting' ? 'bg-status-processing' : 'bg-muted-foreground/40')} />
      {t(`telemetry:status.${status}`)}
    </span>
  )
}

function OtlpHelp() {
  const { t } = useTranslation(['telemetry'])
  return (
    <details className="rounded-xl border bg-card p-3 text-[13px]">
      <summary className="cursor-pointer font-medium">{t('telemetry:otlp.title')}</summary>
      <p className="mt-2 text-muted-foreground">{t('telemetry:otlp.description')}</p>
      <pre className="mt-2 overflow-x-auto rounded-md bg-muted p-2 text-xs">{`OTEL_LOGS_EXPORTER=otlp
OTEL_EXPORTER_OTLP_LOGS_PROTOCOL=http/protobuf
OTEL_EXPORTER_OTLP_LOGS_ENDPOINT=https://<helpdesk public address>/api/v1/otlp/v1/logs
OTEL_EXPORTER_OTLP_LOGS_HEADERS=X-Api-Key=<project API key>
OTEL_SERVICE_NAME=<service name>`}</pre>
    </details>
  )
}
