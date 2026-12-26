import { Link } from '@tanstack/react-router'
import { Activity, Plus, Radar, Radio, ScrollText, SearchX, Settings2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { collectionGrid } from '@/components/collection'
import { EmptyState } from '@/components/empty-state'
import { PageHeader } from '@/components/page-header'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import type { TelemetrySourceDto, TelemetrySourceSaved } from '@/lib/api/generated/model'
import { useProjectList } from '@/lib/api/generated/project/project'
import { useTelemetryList } from '@/lib/api/generated/telemetry/telemetry'
import { useLayoutSpec } from '@/lib/layout'
import { useMe } from '@/lib/session'
import { MonitoringDialog } from './monitoring-dialog'
import { SourceSheet } from './source-sheet'
import { TelemetryTabs } from './telemetry-tabs'
import { ViewTokenDialog } from './view-token-dialog'

const KIND_ICON = { SPRING_ACTUATOR: Activity, PROMETHEUS: Radio, OTLP_PUSH: ScrollText } as const

/** Applications whose live telemetry can be watched (ADR-0008). */
export function TelemetrySourcesPage() {
  const { t } = useTranslation(['telemetry', 'common'])
  const sources = useTelemetryList()
  const { view } = useLayoutSpec().telemetry
  const projects = useProjectList()
  const admin = useMe().data?.role === 'ADMIN'
  const [sheet, setSheet] = useState<{ open: boolean; source: TelemetrySourceDto | null }>({ open: false, source: null })
  const [token, setToken] = useState<TelemetrySourceSaved | null>(null)
  const [monitoring, setMonitoring] = useState<TelemetrySourceDto | null>(null)
  const projectName = (id: number) => projects.data?.find((p) => p.id === id)?.name ?? `#${id}`

  return (
    <>
      <PageHeader
        title={t('telemetry:title')}
        description={t('telemetry:description')}
        actions={admin && (
          <Button size="sm" onClick={() => setSheet({ open: true, source: null })}><Plus />{t('telemetry:sources.create')}</Button>
        )}
      />
      <TelemetryTabs value="sources" />
      {sources.isError ? (
        <EmptyState icon={SearchX} title={t('common:state.error')} description={t('common:state.errorDescription')} action={<Button size="sm" variant="outline" onClick={() => void sources.refetch()}>{t('common:actions.retry')}</Button>} />
      ) : !sources.data ? (
        <div className={collectionGrid(view)}>{[0, 1, 2].map((i) => <Skeleton key={i} className="h-24 rounded-xl" />)}</div>
      ) : sources.data.length === 0 ? (
        <EmptyState
          icon={Activity}
          title={t('telemetry:sources.emptyTitle')}
          description={t('telemetry:sources.emptyDescription')}
          action={admin && <Button size="sm" variant="outline" onClick={() => setSheet({ open: true, source: null })}><Plus />{t('telemetry:sources.create')}</Button>}
        />
      ) : (
        <div className={collectionGrid(view)}>
          {sources.data.map((s) => {
            const Icon = KIND_ICON[s.kind]
            return (
              <div key={s.id} className="group relative rounded-xl border bg-card transition-colors hover:border-foreground/30">
                <Link to="/telemetry/$id" params={{ id: String(s.id) }} className="flex items-start gap-3 p-4">
                  <span className="mt-0.5 flex size-8 shrink-0 items-center justify-center rounded-full bg-muted"><Icon className="size-4" /></span>
                  <span className="min-w-0">
                    <span className="block truncate font-medium">{s.name}</span>
                    <span className="block truncate text-xs text-muted-foreground">{t(`telemetry:kind.${s.kind}`)} · {projectName(s.projectId)}</span>
                    <span className="block truncate text-xs text-muted-foreground">{s.baseUrl ?? s.serviceName ?? t('telemetry:sources.allServices')}</span>
                    {s.monitored && <Badge variant="secondary" className="mt-1.5"><Radar />{t('telemetry:monitoring.badge')}</Badge>}
                  </span>
                </Link>
                {admin && (
                  <div className="absolute top-2 right-2 flex gap-0.5">
                    <Button variant="ghost" size="icon" className="size-7" aria-label={t('telemetry:monitoring.open')} title={t('telemetry:monitoring.open')} onClick={() => setMonitoring(s)}>
                      <Radar />
                    </Button>
                    <Button variant="ghost" size="icon" className="size-7" aria-label={t('common:actions.edit')} onClick={() => setSheet({ open: true, source: s })}>
                      <Settings2 />
                    </Button>
                  </div>
                )}
              </div>
            )
          })}
        </div>
      )}
      <SourceSheet open={sheet.open} source={sheet.source} onOpenChange={(open) => setSheet((s) => ({ ...s, open }))} onToken={setToken} />
      <ViewTokenDialog token={token?.viewToken ?? null} source={token?.source ?? null} onClose={() => setToken(null)} />
      <MonitoringDialog source={monitoring} onClose={() => setMonitoring(null)} />
    </>
  )
}
