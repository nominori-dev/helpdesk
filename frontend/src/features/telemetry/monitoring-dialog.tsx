import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Loader2, Radar } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Switch } from '@/components/ui/switch'
import { errorMessage } from '@/lib/api/errors'
import type { TelemetrySourceDto } from '@/lib/api/generated/model'
import { telemetrySetMonitoring, useTelemetryMonitorStatus } from '@/lib/api/generated/telemetry/telemetry'
import { invalidateTelemetry } from './source-sheet'

/**
 * Background monitoring of a source (ADR-0010): the backend watches the application itself and keeps its recent
 * logs in memory for agents. Pulled sources need the application's token, stored encrypted on the server.
 */
export function MonitoringDialog({ source, onClose }: { source: TelemetrySourceDto | null; onClose: () => void }) {
  const { t, i18n } = useTranslation(['telemetry', 'common'])
  const queryClient = useQueryClient()
  const [enabled, setEnabled] = useState(false)
  const [credential, setCredential] = useState('')
  const [clear, setClear] = useState(false)
  const status = useTelemetryMonitorStatus(source?.id ?? 0, { query: { enabled: !!source, refetchInterval: 5_000 } })
  const pulled = source?.kind !== 'OTLP_PUSH'

  useEffect(() => {
    if (!source) return
    setEnabled(source.monitored ?? false)
    setCredential('')
    setClear(false)
  }, [source])

  const save = useMutation({
    mutationFn: () => telemetrySetMonitoring(source!.id, {
      enabled,
      credential: !pulled ? undefined : clear ? '' : credential.trim() || undefined,
    }),
    onSuccess: () => {
      void invalidateTelemetry(queryClient)
      toast.success(enabled ? t('telemetry:monitoring.enabled') : t('telemetry:monitoring.disabled'))
      onClose()
    },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  const s = status.data
  const time = (ms?: number | null) => (ms ? new Date(ms).toLocaleTimeString(i18n.language) : '—')

  return (
    <Dialog open={!!source} onOpenChange={(o) => !o && onClose()}>
      <DialogContent>
        <DialogHeader>
          <div className="mb-2 grid size-10 place-items-center rounded-full border bg-muted/50"><Radar className="size-4" /></div>
          <DialogTitle>{t('telemetry:monitoring.title', { name: source?.name ?? '' })}</DialogTitle>
          <DialogDescription>{t('telemetry:monitoring.description')}</DialogDescription>
        </DialogHeader>
        <div className="grid gap-5">
          <div className="flex items-center gap-3">
            <Switch id="monitoring-enabled" checked={enabled} onCheckedChange={setEnabled} />
            <Label htmlFor="monitoring-enabled">{t('telemetry:monitoring.toggle')}</Label>
          </div>
          {pulled && (
            <FormField
              id="monitoring-credential"
              label={t('telemetry:monitoring.credential')}
              hint={source?.hasMonitorCredential ? t('telemetry:monitoring.credentialStored') : t('telemetry:monitoring.credentialHint')}
            >
              <Input
                id="monitoring-credential" type="password" autoComplete="off" value={credential} disabled={clear}
                placeholder={source?.hasMonitorCredential ? '••••••••' : t('telemetry:live.tokenPlaceholder')}
                onChange={(e) => setCredential(e.target.value)}
              />
            </FormField>
          )}
          {pulled && source?.hasMonitorCredential && (
            <div className="flex items-center gap-3">
              <Switch id="monitoring-clear" size="sm" checked={clear} onCheckedChange={setClear} />
              <Label htmlFor="monitoring-clear" className="font-normal">{t('telemetry:monitoring.removeCredential')}</Label>
            </div>
          )}
          {s?.monitored && (
            <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 rounded-lg border bg-muted/30 p-3 text-[13px]">
              <dt className="text-muted-foreground">{t('telemetry:monitoring.state')}</dt>
              <dd>{s.running ? t('telemetry:monitoring.running') : t('telemetry:monitoring.stopped')}</dd>
              {pulled && (
                <>
                  <dt className="text-muted-foreground">{t('telemetry:part.health')}</dt>
                  <dd>{s.health ?? '—'} · {time(s.healthAt)}</dd>
                </>
              )}
              <dt className="text-muted-foreground">{t('telemetry:monitoring.buffered')}</dt>
              <dd>{t('telemetry:monitoring.lines', { count: s.bufferedLines })}</dd>
              {Object.entries(s.errors ?? {}).map(([part, message]) => (
                <div key={part} className="contents text-destructive">
                  <dt>{t(`telemetry:part.${part}`, { defaultValue: part })}</dt>
                  <dd className="break-words">{message}</dd>
                </div>
              ))}
            </dl>
          )}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>{t('common:actions.cancel')}</Button>
          <Button disabled={save.isPending} onClick={() => save.mutate()}>
            {save.isPending && <Loader2 className="animate-spin" />}
            {t('common:actions.save')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
