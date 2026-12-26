import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Loader2, PlugZap, Trash2 } from 'lucide-react'
import { motion } from 'motion/react'
import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ActionResultBanner } from '@/components/action-result'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { DynamicFields, type FieldValuesMap, initialValues, missingFields } from '@/components/dynamic-fields'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Separator } from '@/components/ui/separator'
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { errorMessage } from '@/lib/api/errors'
import { connectionCreate, connectionDelete, connectionTest, connectionUpdate } from '@/lib/api/generated/connection/connection'
import type { ActionResult, ConnectionDto, ConnectionTypeDto } from '@/lib/api/generated/model'
import { invalidateConnections } from '@/lib/api/invalidate'
import { spring } from '@/lib/motion'
import { cn } from '@/lib/utils'
import { StatusSync } from './status-sync'
import { TYPE_ICON, typeId } from './type-icon'

export function ConnectionSheet({ open, onOpenChange, connection, initialType, types }: {
  open: boolean
  onOpenChange: (open: boolean) => void
  connection: ConnectionDto | null
  /** A `typeId`. */
  initialType?: string
  types: ConnectionTypeDto[]
}) {
  const { t } = useTranslation(['connections', 'common'])
  const queryClient = useQueryClient()
  const editing = !!connection
  const [type, setType] = useState<string>()
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [values, setValues] = useState<FieldValuesMap>({})
  const [showErrors, setShowErrors] = useState(false)
  const [result, setResult] = useState<ActionResult | null>(null)
  const [confirmDelete, setConfirmDelete] = useState(false)

  const spec = types.find((x) => typeId(x) === type)

  useEffect(() => {
    if (!open) return
    const initial = connection ? typeId(connection) : (initialType ?? (types[0] && typeId(types[0])))
    setType(initial)
    setName(connection?.name ?? '')
    setDescription(connection?.description ?? '')
    setValues(initialValues(types.find((x) => typeId(x) === initial)?.fields ?? [], connection?.values))
    setShowErrors(false)
    setResult(null)
  }, [open, connection, initialType, types])

  const pickType = (next: string) => {
    setType(next)
    setValues(initialValues(types.find((x) => typeId(x) === next)?.fields ?? []))
    setResult(null)
  }

  const missing = useMemo(() => (spec ? missingFields(spec.fields, values, editing) : []), [spec, values, editing])
  const nameMissing = !name.trim()
  const valid = !!spec && !nameMissing && missing.length === 0

  const save = useMutation({
    mutationFn: () =>
      connection
        ? connectionUpdate(connection.id, { name: name.trim(), description: description.trim() || null, values })
        : connectionCreate({ name: name.trim(), type: spec?.type ?? null, pluginType: spec?.pluginType, description: description.trim() || null, values }),
    onSuccess: () => {
      void invalidateConnections(queryClient)
      toast.success(editing ? t('common:form.saved') : t('connections:created'))
      onOpenChange(false)
    },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  const test = useMutation({
    mutationFn: () => connectionTest({ id: connection?.id ?? null, type: spec?.type ?? null, pluginType: spec?.pluginType, values }),
    onMutate: () => setResult(null),
    onSuccess: setResult,
    onError: (e) => setResult({ success: false, message: errorMessage(e, t('common:state.error')), retryable: false }),
  })

  const submit = () => {
    setShowErrors(true)
    if (valid) save.mutate()
  }

  return (
    <>
      <Sheet open={open} onOpenChange={(o) => !save.isPending && onOpenChange(o)}>
        <SheetContent className="flex w-full flex-col gap-0 sm:max-w-lg">
          <SheetHeader className="border-b">
            <SheetTitle>{editing ? t('connections:editTitle', { name: connection.name }) : t('connections:create')}</SheetTitle>
            <SheetDescription>{t('connections:sheetDescription')}</SheetDescription>
          </SheetHeader>
          <form id="connection-form" onSubmit={(e) => { e.preventDefault(); submit() }} className="grid flex-1 content-start gap-5 overflow-y-auto p-4" noValidate>
            {!editing && (
              <div role="radiogroup" aria-label={t('connections:type')} className="grid grid-cols-3 gap-2">
                {types.map((x) => {
                  const active = typeId(x) === type
                  return (
                    <button
                      key={typeId(x)}
                      type="button"
                      role="radio"
                      aria-checked={active}
                      onClick={() => pickType(typeId(x))}
                      className={cn('relative flex flex-col items-center gap-2 rounded-lg border px-2 py-3 text-xs transition-colors', active ? 'border-foreground' : 'text-muted-foreground hover:border-foreground/30 hover:text-foreground')}
                    >
                      {active && <motion.span layoutId="connection-type" transition={spring.layout} className="absolute inset-0 rounded-lg bg-muted/60" />}
                      <span className="relative">{TYPE_ICON[x.type]}</span>
                      <span className="relative max-w-full truncate">{x.pluginType ? x.label : t(`common:connectionType.${x.type}`)}</span>
                    </button>
                  )
                })}
              </div>
            )}
            <FormField id="connection-name" label={t('connections:name')} error={showErrors && nameMissing ? t('common:form.required') : undefined}>
              <Input id="connection-name" value={name} placeholder={t('connections:namePlaceholder')} aria-invalid={showErrors && nameMissing} onChange={(e) => setName(e.target.value)} />
            </FormField>
            <FormField id="connection-description" label={t('connections:descriptionLabel')}>
              <Input id="connection-description" value={description} placeholder={t('connections:descriptionPlaceholder')} onChange={(e) => setDescription(e.target.value)} />
            </FormField>
            {spec && spec.fields.length > 0 && (
              <>
                <Separator />
                <DynamicFields key={typeId(spec)} idPrefix="connection" fields={spec.fields} values={values} onChange={(v) => { setValues(v); setResult(null) }} editing={editing} missing={showErrors ? missing : []} />
              </>
            )}
            <ActionResultBanner result={result} />
            {connection && (connection.type === 'GITHUB' || connection.type === 'GITLAB') && <StatusSync connection={connection} />}
          </form>
          <SheetFooter className="flex-row items-center justify-between border-t">
            <div className="flex gap-2">
              <Button type="button" variant="outline" disabled={!spec || missing.length > 0 || test.isPending} onClick={() => test.mutate()}>
                {test.isPending ? <Loader2 className="animate-spin" /> : <PlugZap />}
                {test.isPending ? t('common:actions.testing') : t('connections:test')}
              </Button>
              {editing && (
                <Button type="button" variant="ghost" size="icon" aria-label={t('common:actions.delete')} onClick={() => setConfirmDelete(true)} className="text-destructive hover:text-destructive">
                  <Trash2 />
                </Button>
              )}
            </div>
            <div className="flex gap-2">
              <Button type="button" variant="ghost" disabled={save.isPending} onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
              <Button type="submit" form="connection-form" disabled={save.isPending}>
                {save.isPending && <Loader2 className="animate-spin" />}
                {editing ? t('common:actions.save') : t('common:actions.create')}
              </Button>
            </div>
          </SheetFooter>
        </SheetContent>
      </Sheet>
      {connection && (
        <ConfirmDialog
          open={confirmDelete}
          onOpenChange={setConfirmDelete}
          title={t('connections:deleteTitle', { name: connection.name })}
          description={t('connections:deleteDescription')}
          confirmLabel={t('common:actions.delete')}
          onConfirm={async () => {
            await connectionDelete(connection.id)
            void invalidateConnections(queryClient)
            toast.success(t('connections:deleted', { name: connection.name }))
            onOpenChange(false)
          }}
        />
      )}
    </>
  )
}
