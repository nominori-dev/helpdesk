import { useMutation, useQueryClient } from '@tanstack/react-query'
import { AlertTriangle, FolderKanban, KeyRound, MoreHorizontal, Plus, Puzzle, RefreshCw, SearchX, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { EmptyState } from '@/components/empty-state'
import { PageHeader } from '@/components/page-header'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { Skeleton } from '@/components/ui/skeleton'
import { Switch } from '@/components/ui/switch'
import { errorMessage } from '@/lib/api/errors'
import type { PluginCredentialsDto, PluginDto } from '@/lib/api/generated/model'
import { getPluginListQueryKey, pluginConfigure, pluginRotate, pluginUninstall, usePluginList } from '@/lib/api/generated/plugin/plugin'
import { formatRelative } from '@/lib/format'
import { cn } from '@/lib/utils'
import { PLUGIN_ICON } from './icons'
import { CredentialsDialog, ProjectsDialog, ReviewDialog } from './plugin-dialogs'
import { invalidatePluginUi } from './use-plugin-ui'

type Asking = { what: 'rotate' | 'uninstall' | 'projects' | 'update'; plugin: PluginDto }

export function PluginsPage() {
  const { t } = useTranslation(['plugins', 'common'])
  const queryClient = useQueryClient()
  const plugins = usePluginList()
  const [installing, setInstalling] = useState(false)
  const [asking, setAsking] = useState<Asking | null>(null)
  const [issued, setIssued] = useState<PluginCredentialsDto | null>(null)

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: getPluginListQueryKey() })
    void invalidatePluginUi(queryClient)
    // types of plugins in the connection and pipeline forms
    void queryClient.invalidateQueries({ predicate: (q) => /connection-types|step-types/.test(String(q.queryKey[0])) })
  }
  const close = () => setAsking(null)
  const install = <Button size="sm" onClick={() => setInstalling(true)}><Plus />{t('plugins:install')}</Button>

  return (
    <>
      <PageHeader title={t('plugins:title')} description={t('plugins:description')} actions={install} />
      {plugins.isError ? (
        <EmptyState icon={SearchX} title={t('common:state.error')} description={t('common:state.errorDescription')} action={<Button size="sm" variant="outline" onClick={() => void plugins.refetch()}>{t('common:actions.retry')}</Button>} />
      ) : !plugins.data ? (
        <div className="grid gap-3">{Array.from({ length: 2 }, (_, i) => <Skeleton key={i} className="h-28 rounded-xl" />)}</div>
      ) : plugins.data.length === 0 ? (
        <EmptyState icon={Puzzle} title={t('plugins:emptyTitle')} description={t('plugins:emptyDescription')} />
      ) : (
        <ul className="grid gap-3">
          {plugins.data.map((p) => <PluginCard key={p.key} plugin={p} onAsk={(what) => setAsking({ what, plugin: p })} onChanged={refresh} />)}
        </ul>
      )}

      <ReviewDialog open={installing} onClose={() => setInstalling(false)} onDone={(credentials) => { refresh(); setIssued(credentials ?? null) }} />
      <ReviewDialog open={asking?.what === 'update'} plugin={asking?.plugin} onClose={close} onDone={refresh} />
      <ProjectsDialog plugin={asking?.what === 'projects' ? asking.plugin : null} onClose={close} onDone={refresh} />
      <CredentialsDialog issued={issued} onClose={() => setIssued(null)} />
      <ConfirmDialog
        open={asking?.what === 'rotate'} onOpenChange={(o) => !o && close()}
        title={t('plugins:rotate.title', { name: asking?.plugin.manifest.name ?? '' })} description={t('plugins:rotate.description')} confirmLabel={t('plugins:rotate.confirm')}
        onConfirm={async () => { if (asking) setIssued(await pluginRotate(asking.plugin.key)); refresh() }}
      />
      <ConfirmDialog
        open={asking?.what === 'uninstall'} onOpenChange={(o) => !o && close()}
        title={t('plugins:uninstall.title', { name: asking?.plugin.manifest.name ?? '' })} description={t('plugins:uninstall.description')} confirmLabel={t('plugins:uninstall.confirm')}
        onConfirm={async () => {
          if (!asking) return
          await pluginUninstall(asking.plugin.key)
          refresh()
          toast.success(t('plugins:uninstall.done', { name: asking.plugin.manifest.name }))
        }}
      />
    </>
  )
}

function PluginCard({ plugin, onAsk, onChanged }: { plugin: PluginDto; onAsk: (what: Asking['what']) => void; onChanged: () => void }) {
  const { t, i18n } = useTranslation(['plugins', 'common'])
  const { manifest } = plugin
  const Icon = PLUGIN_ICON[manifest.icon]
  const toggle = useMutation({
    mutationFn: (enabled: boolean) => pluginConfigure(plugin.key, { enabled, projectIds: plugin.projectIds }),
    onSettled: onChanged,
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })
  const enabled = toggle.isPending ? toggle.variables : plugin.enabled
  const adds = [
    ...manifest.connections.map((c) => c.label),
    ...manifest.steps.map((s) => s.label),
    ...manifest.ui.map((u) => u.title),
  ]
  return (
    <li className="rounded-xl border bg-card p-4">
      <div className="flex items-start gap-3">
        <span className="grid size-9 shrink-0 place-items-center rounded-full border bg-muted/50"><Icon className="size-4" /></span>
        <div className={cn('min-w-0 flex-1', !enabled && 'text-muted-foreground')}>
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="font-medium">{manifest.name}</h2>
            <span className="font-mono text-xs text-muted-foreground">{manifest.version}</span>
            {!enabled && <Badge variant="secondary">{t('plugins:disabled')}</Badge>}
          </div>
          {manifest.description && <p className="mt-0.5 text-[13px] text-muted-foreground">{manifest.description}</p>}
          <p className="mt-2 text-xs text-muted-foreground">
            <span className="font-mono [overflow-wrap:anywhere]">{plugin.baseUrl}</span>
            {' · '}
            {plugin.projectIds ? t('plugins:projects', { count: plugin.projectIds.length }) : t('plugins:allProjects')}
          </p>
          {adds.length > 0 && <div className="mt-2 flex flex-wrap gap-1.5">{adds.map((a, i) => <Badge key={i} variant="outline" className="font-normal">{a}</Badge>)}</div>}
        </div>
        <Switch checked={enabled} disabled={toggle.isPending} onCheckedChange={(on) => toggle.mutate(on)} aria-label={t('plugins:enabled', { name: manifest.name })} />
        <DropdownMenu>
          <DropdownMenuTrigger asChild><Button variant="ghost" size="icon-sm" aria-label={t('common:actions.more')}><MoreHorizontal /></Button></DropdownMenuTrigger>
          <DropdownMenuContent align="end">
            <DropdownMenuItem onSelect={() => onAsk('update')}><RefreshCw />{t('plugins:update.action')}</DropdownMenuItem>
            <DropdownMenuItem onSelect={() => onAsk('projects')}><FolderKanban />{t('plugins:changeProjects')}</DropdownMenuItem>
            <DropdownMenuItem onSelect={() => onAsk('rotate')}><KeyRound />{t('plugins:rotate.confirm')}</DropdownMenuItem>
            <DropdownMenuSeparator />
            <DropdownMenuItem variant="destructive" onSelect={() => onAsk('uninstall')}><Trash2 />{t('plugins:uninstall.confirm')}</DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>
      {plugin.lastError && plugin.lastErrorAt && (
        <p className="mt-3 flex gap-2 rounded-lg border border-status-failed/40 bg-status-failed/10 px-3 py-2 text-xs">
          <AlertTriangle className="mt-px size-3.5 shrink-0 text-status-failed" />
          <span className="min-w-0 [overflow-wrap:anywhere]">{t('plugins:lastError', { when: formatRelative(plugin.lastErrorAt, i18n.language) })} {plugin.lastError}</span>
        </p>
      )}
    </li>
  )
}
