import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Loader2, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { errorMessage } from '@/lib/api/errors'
import type { TelemetrySourceDto, TelemetrySourceSaved } from '@/lib/api/generated/model'
import { useProjectList } from '@/lib/api/generated/project/project'
import { telemetryCreate, telemetryDelete, telemetryRenewViewToken, telemetryUpdate } from '@/lib/api/generated/telemetry/telemetry'

type Kind = TelemetrySourceDto['kind']
const KINDS: Kind[] = ['SPRING_ACTUATOR', 'PROMETHEUS', 'OTLP_PUSH']

export const invalidateTelemetry = (qc: ReturnType<typeof useQueryClient>) =>
  qc.invalidateQueries({ predicate: (q) => typeof q.queryKey[0] === 'string' && q.queryKey[0].startsWith('/internal/api/telemetry') })

/** Create or edit a telemetry source (admin). OTLP sources hand back their viewer token through [onToken]. */
export function SourceSheet({ open, onOpenChange, source, onToken }: {
  open: boolean
  onOpenChange: (open: boolean) => void
  source: TelemetrySourceDto | null
  onToken: (saved: TelemetrySourceSaved) => void
}) {
  const { t } = useTranslation(['telemetry', 'common'])
  const queryClient = useQueryClient()
  const projects = useProjectList()
  const [kind, setKind] = useState<Kind>('SPRING_ACTUATOR')
  const [name, setName] = useState('')
  const [projectId, setProjectId] = useState<string>('')
  const [baseUrl, setBaseUrl] = useState('')
  const [serviceName, setServiceName] = useState('')
  const [interval, setInterval] = useState('5')
  const [touched, setTouched] = useState(false)
  const [confirmDelete, setConfirmDelete] = useState(false)

  useEffect(() => {
    if (!open) return
    setKind(source?.kind ?? 'SPRING_ACTUATOR')
    setName(source?.name ?? '')
    setProjectId(source ? String(source.projectId) : '')
    setBaseUrl(source?.baseUrl ?? '')
    setServiceName(source?.serviceName ?? '')
    setInterval(String(source?.scrapeIntervalSeconds ?? 5))
    setTouched(false)
  }, [open, source])

  const pulled = kind !== 'OTLP_PUSH'
  const valid = !!name.trim() && !!projectId && (!pulled || /^https?:\/\/\S+$/.test(baseUrl.trim()))

  const done = (saved: TelemetrySourceSaved) => {
    void invalidateTelemetry(queryClient)
    if (saved.viewToken) onToken(saved)
    onOpenChange(false)
  }

  const save = useMutation({
    mutationFn: () => {
      const body = {
        projectId: Number(projectId), name: name.trim(), kind,
        baseUrl: pulled ? baseUrl.trim() : null,
        serviceName: pulled ? null : serviceName.trim() || null,
        scrapeIntervalSeconds: Math.min(300, Math.max(2, Number(interval) || 5)),
      }
      return source ? telemetryUpdate(source.id, body) : telemetryCreate(body)
    },
    onSuccess: (saved) => { toast.success(t('common:form.saved')); done(saved) },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  const renew = useMutation({
    mutationFn: () => telemetryRenewViewToken(source!.id),
    onSuccess: done,
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  return (
    <>
      <Sheet open={open} onOpenChange={(o) => !save.isPending && onOpenChange(o)}>
        <SheetContent className="flex w-full flex-col gap-0 sm:max-w-lg">
          <SheetHeader className="border-b">
            <SheetTitle>{source ? t('telemetry:sources.editTitle', { name: source.name }) : t('telemetry:sources.create')}</SheetTitle>
            <SheetDescription>{t('telemetry:sources.sheetDescription')}</SheetDescription>
          </SheetHeader>
          <form id="source-form" className="grid flex-1 content-start gap-5 overflow-y-auto p-4" noValidate onSubmit={(e) => { e.preventDefault(); setTouched(true); if (valid) save.mutate() }}>
            <FormField id="source-kind" label={t('telemetry:sources.kind')} hint={t(`telemetry:kindHint.${kind}`)}>
              <Select value={kind} onValueChange={(v) => setKind(v as Kind)}>
                <SelectTrigger id="source-kind" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>{KINDS.map((k) => <SelectItem key={k} value={k}>{t(`telemetry:kind.${k}`)}</SelectItem>)}</SelectContent>
              </Select>
            </FormField>
            <FormField id="source-name" label={t('telemetry:sources.name')} error={touched && !name.trim() ? t('common:form.required') : undefined}>
              <Input id="source-name" value={name} placeholder="shop-api (prod)" onChange={(e) => setName(e.target.value)} />
            </FormField>
            <FormField id="source-project" label={t('telemetry:sources.project')} hint={kind === 'OTLP_PUSH' ? t('telemetry:sources.projectHintOtlp') : undefined} error={touched && !projectId ? t('common:form.required') : undefined}>
              <Select value={projectId} onValueChange={setProjectId}>
                <SelectTrigger id="source-project" className="w-full"><SelectValue placeholder={t('telemetry:sources.pickProject')} /></SelectTrigger>
                <SelectContent>{(projects.data ?? []).map((p) => <SelectItem key={p.id} value={String(p.id)}>{p.name}</SelectItem>)}</SelectContent>
              </Select>
            </FormField>
            {pulled ? (
              <>
                <FormField id="source-url" label={kind === 'PROMETHEUS' ? t('telemetry:sources.metricsUrl') : t('telemetry:sources.baseUrl')} error={touched && !/^https?:\/\/\S+$/.test(baseUrl.trim()) ? t('telemetry:sources.urlInvalid') : undefined}>
                  <Input id="source-url" value={baseUrl} placeholder={kind === 'PROMETHEUS' ? 'http://10.0.0.5:9100/metrics' : 'http://10.0.0.5:8081'} onChange={(e) => setBaseUrl(e.target.value)} />
                </FormField>
                <FormField id="source-interval" label={t('telemetry:sources.interval')}>
                  <Input id="source-interval" type="number" min={2} max={300} value={interval} onChange={(e) => setInterval(e.target.value)} />
                </FormField>
              </>
            ) : (
              <FormField id="source-service" label={t('telemetry:sources.serviceName')} hint={t('telemetry:sources.serviceNameHint')}>
                <Input id="source-service" value={serviceName} placeholder="checkout" onChange={(e) => setServiceName(e.target.value)} />
              </FormField>
            )}
          </form>
          <SheetFooter className="flex-row items-center justify-between border-t">
            <div className="flex gap-2">
              {source?.kind === 'OTLP_PUSH' && (
                <Button type="button" variant="outline" disabled={renew.isPending} onClick={() => renew.mutate()}>{t('telemetry:sources.renewToken')}</Button>
              )}
              {source && (
                <Button type="button" variant="ghost" size="icon" aria-label={t('common:actions.delete')} onClick={() => setConfirmDelete(true)} className="text-destructive hover:text-destructive">
                  <Trash2 />
                </Button>
              )}
            </div>
            <div className="flex gap-2">
              <Button type="button" variant="ghost" onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
              <Button type="submit" form="source-form" disabled={save.isPending}>
                {save.isPending && <Loader2 className="animate-spin" />}
                {source ? t('common:actions.save') : t('common:actions.create')}
              </Button>
            </div>
          </SheetFooter>
        </SheetContent>
      </Sheet>
      {source && (
        <ConfirmDialog
          open={confirmDelete}
          onOpenChange={setConfirmDelete}
          title={t('telemetry:sources.deleteTitle', { name: source.name })}
          description={t('telemetry:sources.deleteDescription')}
          confirmLabel={t('common:actions.delete')}
          onConfirm={async () => {
            await telemetryDelete(source.id)
            void invalidateTelemetry(queryClient)
            onOpenChange(false)
          }}
        />
      )}
    </>
  )
}
