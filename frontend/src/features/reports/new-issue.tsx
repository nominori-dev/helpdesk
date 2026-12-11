import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { Loader2 } from 'lucide-react'
import { createContext, type ReactNode, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { z } from 'zod'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Switch } from '@/components/ui/switch'
import { Textarea } from '@/components/ui/textarea'
import { applyFieldErrors, errorMessage } from '@/lib/api/errors'
import { useProjectList } from '@/lib/api/generated/project/project'
import { reportCreate } from '@/lib/api/generated/report/report'
import { invalidateReports } from '@/lib/api/invalidate'

const SEVERITIES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'] as const

const schema = z.object({
  projectId: z.string().min(1),
  title: z.string().trim().min(1).max(200),
  severity: z.enum(SEVERITIES),
  description: z.string().max(10_000),
  reproSteps: z.string().max(10_000),
  appVersion: z.string().max(100),
  os: z.string().max(100),
  runPipeline: z.boolean(),
})
type Values = z.infer<typeof schema>
const FIELDS = ['projectId', 'title', 'severity', 'description', 'reproSteps', 'appVersion', 'os'] as const

const NewIssueContext = createContext<(projectId?: number) => void>(() => {})

/** Opens the New issue dialog from anywhere in the app (reports, board, command menu). */
export const useNewIssue = () => useContext(NewIssueContext)

export function NewIssueProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<{ open: boolean; projectId?: number }>({ open: false })
  const open = useCallback((projectId?: number) => setState({ open: true, projectId }), [])
  return (
    <NewIssueContext.Provider value={open}>
      {children}
      <NewIssueDialog open={state.open} projectId={state.projectId} onOpenChange={(o) => setState((s) => ({ ...s, open: o }))} />
    </NewIssueContext.Provider>
  )
}

function NewIssueDialog({ open, projectId, onOpenChange }: { open: boolean; projectId?: number; onOpenChange: (o: boolean) => void }) {
  const { t } = useTranslation(['reports', 'common'])
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const projects = useProjectList({ query: { enabled: open } })
  const defaults = useMemo<Values>(
    () => ({ projectId: projectId ? String(projectId) : '', title: '', severity: 'MEDIUM', description: '', reproSteps: '', appVersion: '', os: '', runPipeline: true }),
    [projectId],
  )
  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: defaults })
  const { register, handleSubmit, control, formState, reset, setError, watch, setValue } = form

  useEffect(() => {
    if (open) reset(defaults)
  }, [open, defaults, reset])

  // Preselect the only/first real project once the list arrives.
  const list = projects.data
  useEffect(() => {
    if (!open || !list?.length || form.getValues('projectId')) return
    const pick = list.find((p) => !p.isDefault) ?? list[0]
    if (pick) setValue('projectId', String(pick.id))
  }, [open, list, form, setValue])

  const selected = list?.find((p) => String(p.id) === watch('projectId'))

  const create = useMutation({
    mutationFn: (v: Values) =>
      reportCreate({
        projectId: Number(v.projectId),
        title: v.title.trim(),
        severity: v.severity,
        description: v.description || null,
        reproSteps: v.reproSteps || null,
        appVersion: v.appVersion || null,
        os: v.os || null,
        runPipeline: v.runPipeline && !selected?.isDefault,
      }),
    onSuccess: (created) => {
      void invalidateReports(queryClient)
      onOpenChange(false)
      toast.success(t('reports:newIssue.created', { id: created.id }), {
        action: { label: t('common:actions.open'), onClick: () => void navigate({ to: '/reports/$id', params: { id: String(created.id) } }) },
      })
    },
    onError: (e) => {
      if (!applyFieldErrors(e, setError, FIELDS)) toast.error(errorMessage(e, t('common:state.error')))
    },
  })

  const err = (name: keyof Values) => (formState.errors[name] ? (formState.errors[name]?.type === 'server' ? formState.errors[name]?.message : t('common:form.required')) : undefined)

  return (
    <Dialog open={open} onOpenChange={(o) => !create.isPending && onOpenChange(o)}>
      <DialogContent className="sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>{t('reports:newIssue.title')}</DialogTitle>
          <DialogDescription>{t('reports:newIssue.description')}</DialogDescription>
        </DialogHeader>
        <form id="new-issue" onSubmit={handleSubmit((v) => create.mutate(v))} className="grid gap-4" noValidate>
          <div className="grid gap-4 sm:grid-cols-[1fr_10rem]">
            <FormField id="ni-project" label={t('reports:columns.project')} error={err('projectId')}>
              <Controller
                control={control}
                name="projectId"
                render={({ field }) => (
                  <Select value={field.value} onValueChange={field.onChange}>
                    <SelectTrigger id="ni-project" className="w-full" aria-invalid={!!formState.errors.projectId}>
                      <SelectValue placeholder={t('reports:newIssue.pickProject')} />
                    </SelectTrigger>
                    <SelectContent>
                      {(list ?? []).map((p) => (
                        <SelectItem key={p.id} value={String(p.id)}>{p.name}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                )}
              />
            </FormField>
            <FormField id="ni-severity" label={t('reports:columns.severity')}>
              <Controller
                control={control}
                name="severity"
                render={({ field }) => (
                  <Select value={field.value} onValueChange={field.onChange}>
                    <SelectTrigger id="ni-severity" className="w-full"><SelectValue /></SelectTrigger>
                    <SelectContent>
                      {SEVERITIES.map((s) => <SelectItem key={s} value={s}>{t(`common:severity.${s}`)}</SelectItem>)}
                    </SelectContent>
                  </Select>
                )}
              />
            </FormField>
          </div>
          <FormField id="ni-title" label={t('reports:columns.title')} error={err('title')}>
            <Input id="ni-title" autoFocus placeholder={t('reports:newIssue.titlePlaceholder')} aria-invalid={!!formState.errors.title} {...register('title')} />
          </FormField>
          <FormField id="ni-description" label={t('reports:detail.description')} error={err('description')}>
            <Textarea id="ni-description" className="min-h-24" {...register('description')} />
          </FormField>
          <FormField id="ni-repro" label={t('reports:detail.reproSteps')} error={err('reproSteps')}>
            <Textarea id="ni-repro" className="min-h-20" placeholder={t('reports:newIssue.reproPlaceholder')} {...register('reproSteps')} />
          </FormField>
          <div className="grid gap-4 sm:grid-cols-2">
            <FormField id="ni-version" label={t('reports:detail.appVersion')} error={err('appVersion')}>
              <Input id="ni-version" placeholder="2.4.1" {...register('appVersion')} />
            </FormField>
            <FormField id="ni-os" label={t('reports:detail.os')} error={err('os')}>
              <Input id="ni-os" placeholder="iOS 19" {...register('os')} />
            </FormField>
          </div>
          <div className="flex items-center justify-between gap-4 rounded-lg border px-3 py-2.5">
            <div>
              <Label htmlFor="ni-run">{t('reports:newIssue.runPipeline')}</Label>
              <p className="text-xs text-muted-foreground">
                {selected?.isDefault ? t('reports:newIssue.runPipelineDefault') : t('reports:newIssue.runPipelineHint')}
              </p>
            </div>
            <Controller
              control={control}
              name="runPipeline"
              render={({ field }) => (
                <Switch id="ni-run" checked={field.value && !selected?.isDefault} disabled={selected?.isDefault} onCheckedChange={field.onChange} />
              )}
            />
          </div>
        </form>
        <DialogFooter>
          <Button variant="outline" disabled={create.isPending} onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
          <Button type="submit" form="new-issue" disabled={create.isPending}>
            {create.isPending && <Loader2 className="animate-spin" />}
            {t('reports:newIssue.submit')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
