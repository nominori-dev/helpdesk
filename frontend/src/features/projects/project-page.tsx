import { useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from '@tanstack/react-router'
import { ArrowLeft, Info, KeyRound, SearchX, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { EmptyState } from '@/components/empty-state'
import { KeyRevealDialog } from '@/components/key-reveal-dialog'
import { UnderlineTabs } from '@/components/underline-tabs'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { ApiError } from '@/lib/api/http'
import { invalidateProjects, invalidateReports } from '@/lib/api/invalidate'
import type { IssuedKeyDto } from '@/lib/api/generated/model'
import { projectDelete, projectRotateKey, useProjectGet } from '@/lib/api/generated/project/project'
import { PluginContent } from '@/features/plugins/plugin-panel'
import { usePluginUi } from '@/features/plugins/use-plugin-ui'
import { PipelineEditor } from './pipeline-editor'

/** `pipeline`, `settings` or a plugin's tab as `<plugin>/<key>`. */
export type ProjectTab = string

export function ProjectPage({ id, tab }: { id: number; tab: ProjectTab }) {
  const { t } = useTranslation(['projects', 'common', 'plugins'])
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const project = useProjectGet(id)
  const [issued, setIssued] = useState<IssuedKeyDto | null>(null)
  const [confirm, setConfirm] = useState<'rotate' | 'delete' | null>(null)
  const p = project.data
  const pluginTabs = usePluginUi('project.tab', id)
  const pluginTab = pluginTabs.find((ui) => `${ui.plugin}/${ui.key}` === tab)

  if (project.isError) {
    const notFound = project.error instanceof ApiError && project.error.status === 404
    return (
      <EmptyState
        icon={SearchX}
        title={notFound ? t('projects:notFound') : t('common:state.error')}
        action={<Button size="sm" variant="outline" asChild><Link to="/projects">{t('common:actions.back')}</Link></Button>}
      />
    )
  }

  return (
    <>
      <Link to="/projects" className="mb-4 inline-flex items-center gap-1.5 text-[13px] text-muted-foreground transition-colors hover:text-foreground">
        <ArrowLeft className="size-3.5" />
        {t('common:nav.projects')}
      </Link>
      <div className="mb-6 flex items-center gap-3">
        {p ? (
          <>
            <span className="grid size-10 place-items-center rounded-full border bg-muted/50 font-semibold uppercase">{p.name.slice(0, 1)}</span>
            <div>
              <div className="flex items-center gap-2">
                <h1 className="text-2xl font-semibold tracking-tight">{p.name}</h1>
                {p.isDefault && <Badge variant="secondary">{t('projects:default')}</Badge>}
              </div>
              <Link to="/reports" search={{ projectId: p.id }} className="text-[13px] text-muted-foreground hover:text-foreground hover:underline">{t('projects:viewReports')}</Link>
            </div>
          </>
        ) : (
          <Skeleton className="h-10 w-64" />
        )}
      </div>

      <UnderlineTabs
        value={tab}
        onChange={(next) => void navigate({ to: '/projects/$id', params: { id: String(id) }, search: { tab: next === 'pipeline' ? undefined : next }, replace: true })}
        tabs={[{ value: 'pipeline', label: t('projects:tabs.pipeline') }, { value: 'settings', label: t('projects:tabs.settings') }, ...pluginTabs.map((ui) => ({ value: `${ui.plugin}/${ui.key}`, label: ui.title }))]}
      />

      {!p ? (
        <Skeleton className="h-48 rounded-xl" />
      ) : pluginTab ? (
        <div key={tab} className="grid gap-4">
          <PluginContent ui={pluginTab} projectId={p.id} />
          <p className="text-xs text-muted-foreground">{t('plugins:view.from', { plugin: pluginTab.pluginName })}</p>
        </div>
      ) : tab !== 'settings' ? (
        p.isDefault ? (
          <div className="flex gap-3 rounded-xl border bg-muted/30 p-4 text-sm">
            <Info className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
            <div>
              <p className="font-medium">{t('projects:defaultPipelineTitle')}</p>
              <p className="mt-1 text-muted-foreground">{t('projects:defaultPipelineDescription')}</p>
            </div>
          </div>
        ) : (
          <PipelineEditor projectId={p.id} />
        )
      ) : (
        <div className="grid gap-6">
          <SettingsCard title={t('projects:apiKey.title')} description={p.isDefault ? t('projects:apiKey.defaultDescription') : t('projects:apiKey.description')}>
            <Button variant="outline" size="sm" onClick={() => setConfirm('rotate')}>
              <KeyRound />
              {t('projects:apiKey.rotate')}
            </Button>
          </SettingsCard>
          {!p.isDefault && (
            <SettingsCard title={t('projects:danger.title')} description={t('projects:danger.description')} danger>
              <Button variant="destructive" size="sm" onClick={() => setConfirm('delete')}>
                <Trash2 />
                {t('projects:danger.delete')}
              </Button>
            </SettingsCard>
          )}
        </div>
      )}

      {p && (
        <>
          <ConfirmDialog
            open={confirm === 'rotate'}
            onOpenChange={(o) => !o && setConfirm(null)}
            title={t('projects:apiKey.rotateTitle')}
            description={t('projects:apiKey.rotateDescription')}
            confirmLabel={t('projects:apiKey.rotate')}
            onConfirm={async () => setIssued(await projectRotateKey(p.id))}
          />
          <ConfirmDialog
            open={confirm === 'delete'}
            onOpenChange={(o) => !o && setConfirm(null)}
            title={t('projects:danger.deleteTitle', { name: p.name })}
            description={t('projects:danger.deleteDescription')}
            confirmLabel={t('projects:danger.delete')}
            onConfirm={async () => {
              await projectDelete(p.id)
              void invalidateProjects(queryClient)
              void invalidateReports(queryClient)
              toast.success(t('projects:danger.deleted', { name: p.name }))
              void navigate({ to: '/projects' })
            }}
          />
          <KeyRevealDialog issued={issued} onClose={() => setIssued(null)} />
        </>
      )}
    </>
  )
}

function SettingsCard({ title, description, danger, children }: { title: string; description: string; danger?: boolean; children: React.ReactNode }) {
  return (
    <section className={danger ? 'rounded-xl border border-destructive/40' : 'rounded-xl border'}>
      <div className="p-4">
        <h2 className="font-medium">{title}</h2>
        <p className="mt-1 text-[13px] text-muted-foreground">{description}</p>
      </div>
      <div className={danger ? 'flex justify-end border-t border-destructive/40 bg-destructive/5 px-4 py-3' : 'flex justify-end border-t bg-muted/30 px-4 py-3'}>{children}</div>
    </section>
  )
}
