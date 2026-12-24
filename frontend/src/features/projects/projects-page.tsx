import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { ArrowUpRight, FolderKanban, Loader2, Plus, SearchX } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { useEffect, useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { collectionGrid } from '@/components/collection'
import { EmptyState } from '@/components/empty-state'
import { FormField } from '@/components/form-field'
import { KeyRevealDialog } from '@/components/key-reveal-dialog'
import { PageHeader } from '@/components/page-header'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { applyFieldErrors, errorMessage } from '@/lib/api/errors'
import type { IssuedKeyDto } from '@/lib/api/generated/model'
import { projectCreate, useProjectList } from '@/lib/api/generated/project/project'
import { invalidateProjects } from '@/lib/api/invalidate'
import { useLayoutSpec } from '@/lib/layout'
import { listItem, spring } from '@/lib/motion'
import { cn } from '@/lib/utils'

export function ProjectsPage() {
  const { t } = useTranslation(['projects', 'common'])
  const projects = useProjectList()
  const { view } = useLayoutSpec().projects
  const asList = view === 'LIST'
  const [createOpen, setCreateOpen] = useState(false)
  const [issued, setIssued] = useState<IssuedKeyDto | null>(null)
  const list = [...(projects.data ?? [])].sort((a, b) => Number(b.isDefault) - Number(a.isDefault) || a.name.localeCompare(b.name))

  return (
    <>
      <PageHeader
        title={t('projects:title')}
        description={t('projects:description')}
        actions={
          <Button size="sm" onClick={() => setCreateOpen(true)}>
            <Plus />
            {t('projects:create')}
          </Button>
        }
      />
      {projects.isError ? (
        <EmptyState icon={SearchX} title={t('common:state.error')} description={t('common:state.errorDescription')} action={<Button size="sm" variant="outline" onClick={() => void projects.refetch()}>{t('common:actions.retry')}</Button>} />
      ) : !projects.data ? (
        <div className={collectionGrid(view)}>{Array.from({ length: 3 }, (_, i) => <Skeleton key={i} className="h-28 rounded-xl" />)}</div>
      ) : (
        <motion.div layout className={collectionGrid(view)}>
          <AnimatePresence initial={false}>
            {list.map((p, i) => (
              <motion.div key={p.id} layout {...listItem} transition={{ ...spring.layout, delay: Math.min(i, 8) * 0.02 }}>
                <Link
                  to="/projects/$id"
                  params={{ id: String(p.id) }}
                  className={cn('group flex h-full justify-between rounded-xl border bg-card transition-[border-color,box-shadow] hover:border-foreground/25 hover:shadow-sm', asList ? 'flex-wrap items-center gap-x-6 gap-y-2 px-4 py-3' : 'flex-col gap-6 p-4')}
                >
                  <div className="flex items-start justify-between gap-3">
                    <div className="flex min-w-0 items-center gap-3">
                      <span className="grid size-9 shrink-0 place-items-center rounded-full border bg-muted/50 text-sm font-semibold uppercase">{p.name.slice(0, 1)}</span>
                      <div className="min-w-0">
                        <p className="truncate font-medium">{p.name}</p>
                        <p className="font-mono text-xs text-muted-foreground">#{p.id}</p>
                      </div>
                    </div>
                    <ArrowUpRight className="size-4 shrink-0 text-muted-foreground opacity-0 transition-opacity group-hover:opacity-100" />
                  </div>
                  <div className="flex items-center justify-between gap-2 text-xs text-muted-foreground">
                    <span className="truncate">{p.isDefault ? t('projects:defaultHint') : t('projects:openPipeline')}</span>
                    {p.isDefault && <Badge variant="secondary">{t('projects:default')}</Badge>}
                  </div>
                </Link>
              </motion.div>
            ))}
          </AnimatePresence>
          {list.length <= 1 && (
            <button type="button" onClick={() => setCreateOpen(true)} className="flex min-h-28 flex-col items-center justify-center gap-2 rounded-xl border border-dashed text-sm text-muted-foreground transition-colors hover:border-foreground/25 hover:text-foreground">
              <FolderKanban className="size-4" />
              {t('projects:createFirst')}
            </button>
          )}
        </motion.div>
      )}
      <CreateProjectDialog open={createOpen} onOpenChange={setCreateOpen} onCreated={setIssued} />
      <KeyRevealDialog issued={issued} onClose={() => setIssued(null)} />
    </>
  )
}

const schema = z.object({ name: z.string().trim().min(1).max(100) })

function CreateProjectDialog({ open, onOpenChange, onCreated }: { open: boolean; onOpenChange: (o: boolean) => void; onCreated: (k: IssuedKeyDto) => void }) {
  const { t } = useTranslation(['projects', 'common'])
  const queryClient = useQueryClient()
  const { register, handleSubmit, formState, reset, setError } = useForm<{ name: string }>({ resolver: zodResolver(schema), defaultValues: { name: '' } })
  useEffect(() => {
    if (open) reset({ name: '' })
  }, [open, reset])

  const create = useMutation({
    mutationFn: (name: string) => projectCreate({ name }),
    onSuccess: (issued) => {
      void invalidateProjects(queryClient)
      onOpenChange(false)
      onCreated(issued)
    },
    onError: (e) => {
      if (!applyFieldErrors(e, setError, ['name'])) setError('name', { type: 'server', message: errorMessage(e, t('common:state.error')) })
    },
  })
  const nameError = formState.errors.name

  return (
    <Dialog open={open} onOpenChange={(o) => !create.isPending && onOpenChange(o)}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('projects:create')}</DialogTitle>
          <DialogDescription>{t('projects:createDescription')}</DialogDescription>
        </DialogHeader>
        <form id="create-project" onSubmit={handleSubmit((v) => create.mutate(v.name.trim()))} noValidate>
          <FormField id="project-name" label={t('projects:name')} error={nameError ? (nameError.type === 'server' ? nameError.message : t('common:form.required')) : undefined}>
            <Input id="project-name" autoFocus placeholder="Mobile App" aria-invalid={!!nameError} {...register('name')} />
          </FormField>
        </form>
        <DialogFooter>
          <Button variant="outline" disabled={create.isPending} onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
          <Button type="submit" form="create-project" disabled={create.isPending}>
            {create.isPending && <Loader2 className="animate-spin" />}
            {t('common:actions.create')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
