import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { FlaskConical, Loader2 } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ActionResultBanner } from '@/components/action-result'
import { DynamicFields, type FieldValuesMap, initialValues, missingFields } from '@/components/dynamic-fields'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Label } from '@/components/ui/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Separator } from '@/components/ui/separator'
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Switch } from '@/components/ui/switch'
import { typeId } from '@/features/connections/type-icon'
import { errorMessage } from '@/lib/api/errors'
import { useConnectionList } from '@/lib/api/generated/connection/connection'
import type { ActionResult, StepDto, StepTypeDto, StepWriteRequest } from '@/lib/api/generated/model'
import { getPipelineStepListQueryKey, pipelineStepCreate, pipelineStepTest, pipelineStepUpdate } from '@/lib/api/generated/pipeline-step/pipeline-step'

const SEVERITIES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'] as const
const ANY = '__any'

/** Create or edit one pipeline step. [step] null = new step. */
export function StepSheet({ open, onOpenChange, projectId, step, stepTypes }: {
  open: boolean
  onOpenChange: (open: boolean) => void
  projectId: number
  step: StepDto | null
  stepTypes: StepTypeDto[]
}) {
  const { t } = useTranslation(['projects', 'common'])
  const queryClient = useQueryClient()
  const editing = !!step
  const [type, setType] = useState('')
  const [connectionId, setConnectionId] = useState('')
  const [values, setValues] = useState<FieldValuesMap>({})
  const [minSeverity, setMinSeverity] = useState<string>(ANY)
  const [stopOnFailure, setStopOnFailure] = useState(false)
  const [enabled, setEnabled] = useState(true)
  const [showErrors, setShowErrors] = useState(false)
  const [result, setResult] = useState<ActionResult | null>(null)

  const spec = stepTypes.find((s) => typeId(s) === type)
  const connections = useConnectionList(
    spec?.connectionType ? { type: spec.connectionType, pluginType: spec.connectionPluginType ?? undefined } : undefined,
    { query: { enabled: open && !!spec?.connectionType } },
  )

  // Reset the form whenever the sheet opens for a step (or for a new one).
  useEffect(() => {
    if (!open) return
    const initialType = step ? typeId(step) : stepTypes[0] ? typeId(stepTypes[0]) : ''
    const s = stepTypes.find((x) => typeId(x) === initialType)
    setType(initialType)
    setConnectionId(step?.connectionId ? String(step.connectionId) : '')
    setValues(initialValues(s?.fields ?? [], step?.values))
    setMinSeverity(step?.minSeverity ?? ANY)
    setStopOnFailure(step?.stopOnFailure ?? false)
    setEnabled(step?.enabled ?? true)
    setShowErrors(false)
    setResult(null)
  }, [open, step, stepTypes])

  // Preselect the only connection of the chosen type.
  const available = spec?.connectionType ? connections.data : undefined
  useEffect(() => {
    if (available && !connectionId && available.length === 1 && available[0]) setConnectionId(String(available[0].id))
  }, [available, connectionId])

  const changeType = (next: string) => {
    const s = stepTypes.find((x) => typeId(x) === next)
    setType(next)
    setConnectionId('')
    setValues(initialValues(s?.fields ?? []))
    setResult(null)
  }

  const missing = useMemo(() => (spec ? missingFields(spec.fields, values, editing) : []), [spec, values, editing])
  const valid = !!spec && (!spec.connectionType || !!connectionId) && missing.length === 0

  const action = () => ({ type: spec?.type ?? null, pluginType: spec?.pluginType, connectionId: spec?.connectionType && connectionId ? Number(connectionId) : null, values })
  const body = (): StepWriteRequest => ({
    ...action(),
    minSeverity: minSeverity === ANY ? null : (minSeverity as StepWriteRequest['minSeverity']),
    stopOnFailure,
    enabled,
  })

  const save = useMutation({
    mutationFn: () => (step ? pipelineStepUpdate(step.id, body()) : pipelineStepCreate(projectId, body())),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: getPipelineStepListQueryKey(projectId) })
      toast.success(editing ? t('common:form.saved') : t('projects:steps.added'))
      onOpenChange(false)
    },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  const test = useMutation({
    mutationFn: () => pipelineStepTest({ projectId, ...action() }),
    onMutate: () => setResult(null),
    onSuccess: setResult,
    onError: (e) => setResult({ success: false, message: errorMessage(e, t('common:state.error')), retryable: false }),
  })

  const submit = () => {
    setShowErrors(true)
    if (valid) save.mutate()
  }

  return (
    <Sheet open={open} onOpenChange={(o) => !save.isPending && onOpenChange(o)}>
      <SheetContent className="flex w-full flex-col gap-0 sm:max-w-lg">
        <SheetHeader className="border-b">
          <SheetTitle>{editing ? t('projects:steps.editTitle') : t('projects:steps.addTitle')}</SheetTitle>
          <SheetDescription>{t('projects:steps.sheetDescription')}</SheetDescription>
        </SheetHeader>
        <form id="step-form" onSubmit={(e) => { e.preventDefault(); submit() }} className="grid flex-1 content-start gap-5 overflow-y-auto p-4" noValidate>
          <FormField id="step-type" label={t('projects:steps.type')}>
            <Select value={type} onValueChange={changeType} disabled={editing}>
              <SelectTrigger id="step-type" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {stepTypes.map((s) => <SelectItem key={typeId(s)} value={typeId(s)}>{s.label}</SelectItem>)}
              </SelectContent>
            </Select>
          </FormField>

          {spec?.connectionType && <FormField
            id="step-connection"
            label={t('projects:steps.connection')}
            error={showErrors && !connectionId ? t('common:form.required') : undefined}
            hint={available && available.length === 0 ? (
              <>
                {t('projects:steps.noConnections', { type: spec?.pluginType ? spec.label : spec?.connectionType ? t(`common:connectionType.${spec.connectionType}`) : '' })}{' '}
                <Link to="/connections" className="text-foreground underline underline-offset-4">{t('projects:steps.createConnection')}</Link>
              </>
            ) : undefined}
          >
            <Select value={connectionId} onValueChange={(v) => { setConnectionId(v); setResult(null) }}>
              <SelectTrigger id="step-connection" className="w-full" aria-invalid={showErrors && !connectionId}>
                <SelectValue placeholder={t('projects:steps.pickConnection')} />
              </SelectTrigger>
              <SelectContent>
                {(available ?? []).map((c) => <SelectItem key={c.id} value={String(c.id)}>{c.name}</SelectItem>)}
              </SelectContent>
            </Select>
          </FormField>}

          {spec && spec.fields.length > 0 && (
            <>
              <Separator />
              <DynamicFields idPrefix="step" fields={spec.fields} values={values} onChange={(v) => { setValues(v); setResult(null) }} editing={editing} missing={showErrors ? missing : []} />
            </>
          )}

          <Separator />
          <FormField id="step-severity" label={t('projects:steps.minSeverity')} hint={t('projects:steps.minSeverityHint')}>
            <Select value={minSeverity} onValueChange={setMinSeverity}>
              <SelectTrigger id="step-severity" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value={ANY}>{t('projects:steps.anySeverity')}</SelectItem>
                {SEVERITIES.map((s) => <SelectItem key={s} value={s}>{t('projects:steps.atLeast', { severity: t(`common:severity.${s}`) })}</SelectItem>)}
              </SelectContent>
            </Select>
          </FormField>
          <ToggleRow id="step-stop" label={t('projects:steps.stopOnFailure')} hint={t('projects:steps.stopOnFailureHint')} checked={stopOnFailure} onChange={setStopOnFailure} />
          <ToggleRow id="step-enabled" label={t('projects:steps.enabled')} hint={t('projects:steps.enabledHint')} checked={enabled} onChange={setEnabled} />

          <ActionResultBanner result={result} />
        </form>
        <SheetFooter className="flex-row justify-between border-t">
          <Button type="button" variant="outline" disabled={!valid || test.isPending} onClick={() => test.mutate()}>
            {test.isPending ? <Loader2 className="animate-spin" /> : <FlaskConical />}
            {test.isPending ? t('common:actions.testing') : t('projects:steps.test')}
          </Button>
          <div className="flex gap-2">
            <Button type="button" variant="ghost" disabled={save.isPending} onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
            <Button type="submit" form="step-form" disabled={save.isPending}>
              {save.isPending && <Loader2 className="animate-spin" />}
              {editing ? t('common:actions.save') : t('projects:steps.add')}
            </Button>
          </div>
        </SheetFooter>
      </SheetContent>
    </Sheet>
  )
}

function ToggleRow({ id, label, hint, checked, onChange }: { id: string; label: string; hint: string; checked: boolean; onChange: (v: boolean) => void }) {
  return (
    <div className="flex items-center justify-between gap-4">
      <div>
        <Label htmlFor={id}>{label}</Label>
        <p className="text-xs text-muted-foreground">{hint}</p>
      </div>
      <Switch id={id} checked={checked} onCheckedChange={onChange} />
    </div>
  )
}
