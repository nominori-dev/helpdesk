import { useMutation } from '@tanstack/react-query'
import { ExternalLink, KeyRound, Loader2 } from 'lucide-react'
import { type ReactNode, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { CopyLine } from '@/components/copy-line'
import { FormField } from '@/components/form-field'
import { ProjectAccess } from '@/components/project-access'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { errorMessage } from '@/lib/api/errors'
import type { PluginCredentialsDto, PluginDto, PluginManifest, PluginPreviewDto } from '@/lib/api/generated/model'
import { pluginConfigure, pluginInstall, pluginPreview, pluginUpdate } from '@/lib/api/generated/plugin/plugin'
import { PLUGIN_ICON } from './icons'

/**
 * Installs a plugin, or updates [plugin]: first its address, then a review of what it asks for. Only the reviewed
 * manifest is installed; the backend refuses when the plugin has changed since.
 */
export function ReviewDialog({ open, plugin, onClose, onDone }: {
  open: boolean
  plugin?: PluginDto
  onClose: () => void
  onDone: (credentials?: PluginCredentialsDto) => void
}) {
  const { t } = useTranslation(['plugins', 'common'])
  const [url, setUrl] = useState('')
  const [review, setReview] = useState<PluginPreviewDto | null>(null)
  const [projectIds, setProjectIds] = useState<number[] | null>(null)

  useEffect(() => {
    if (!open) return
    setUrl(plugin?.baseUrl ?? '')
    setReview(null)
    setProjectIds(null)
  }, [open, plugin])

  const preview = useMutation({ mutationFn: () => pluginPreview({ url: url.trim() }), onSuccess: setReview })
  const apply = useMutation({
    mutationFn: async ({ baseUrl, digest }: PluginPreviewDto) => {
      if (!plugin) return pluginInstall({ url: baseUrl, digest, projectIds })
      await pluginUpdate(plugin.key, { url: baseUrl, digest })
      return undefined
    },
    onSuccess: (credentials) => {
      toast.success(plugin ? t('plugins:update.done') : t('plugins:installed'))
      onDone(credentials)
      onClose()
    },
    onError: (e) => {
      toast.error(errorMessage(e, t('common:state.error')))
      setReview(null)
    },
  })
  const pending = preview.isPending || apply.isPending

  return (
    <Dialog open={open} onOpenChange={(o) => !o && !pending && onClose()}>
      <DialogContent className="max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>{plugin ? t('plugins:update.title', { name: plugin.manifest.name }) : t('plugins:install')}</DialogTitle>
          <DialogDescription>{review ? t('plugins:review.description') : t('plugins:urlDescription')}</DialogDescription>
        </DialogHeader>
        {!review ? (
          <form id="plugin-url-form" noValidate onSubmit={(e) => { e.preventDefault(); if (url.trim()) preview.mutate() }}>
            <FormField id="plugin-url" label={t('plugins:url')} error={preview.isError ? errorMessage(preview.error, t('common:state.error')) : undefined}>
              <Input id="plugin-url" type="url" value={url} placeholder="https://plugin.example.com" autoFocus onChange={(e) => { setUrl(e.target.value); preview.reset() }} />
            </FormField>
          </form>
        ) : (
          <div className="grid gap-5">
            <ManifestReview manifest={review.manifest} installed={plugin?.manifest} />
            {!plugin && <ProjectAccess idPrefix="plugin" value={projectIds} onChange={setProjectIds} />}
          </div>
        )}
        <DialogFooter>
          <Button variant="ghost" disabled={pending} onClick={() => (review ? setReview(null) : onClose())}>{review ? t('common:actions.back') : t('common:actions.cancel')}</Button>
          {review ? (
            <Button disabled={pending || projectIds?.length === 0} onClick={() => apply.mutate(review)}>
              {pending && <Loader2 className="animate-spin" />}
              {plugin ? t('plugins:update.confirm') : t('plugins:review.confirm')}
            </Button>
          ) : (
            <Button type="submit" form="plugin-url-form" disabled={pending || !url.trim()}>
              {pending && <Loader2 className="animate-spin" />}
              {t('plugins:review.action')}
            </Button>
          )}
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

/** What the plugin may do and adds; for an update, new items are marked. */
function ManifestReview({ manifest, installed }: { manifest: PluginManifest; installed?: PluginManifest }) {
  const { t } = useTranslation(['plugins'])
  const Icon = PLUGIN_ICON[manifest.icon]
  const isNew = (known: string[] | undefined, key: string) => !!known && !known.includes(key)
  return (
    <div className="grid gap-4">
      <div className="flex items-start gap-3">
        <span className="grid size-9 shrink-0 place-items-center rounded-full border bg-muted/50"><Icon className="size-4" /></span>
        <div className="min-w-0">
          <p className="font-medium">
            {manifest.name} <span className="font-mono text-xs font-normal text-muted-foreground">{installed && installed.version !== manifest.version ? `${installed.version} → ` : ''}{manifest.version}</span>
          </p>
          {manifest.description && <p className="text-[13px] text-muted-foreground">{manifest.description}</p>}
          {manifest.homepage && (
            <a href={manifest.homepage} target="_blank" rel="noreferrer" className="mt-0.5 inline-flex max-w-full items-center gap-1 text-xs text-muted-foreground underline-offset-4 hover:underline">
              <span className="truncate">{manifest.homepage}</span><ExternalLink className="size-3 shrink-0" />
            </a>
          )}
        </div>
      </div>
      <Group title={t('plugins:review.can')}>
        {manifest.permissions.map((p) => <Item key={p} isNew={isNew(installed?.permissions, p)}>{t(`plugins:permission.${PERMISSION_KEY[p]}`)}</Item>)}
        {manifest.events.length > 0 && <Item isNew={manifest.events.some((e) => isNew(installed?.events, e))}>{t('plugins:review.events')}</Item>}
        {manifest.steps.length > 0 && <Item isNew={!!installed && !installed.steps.length}>{t('plugins:review.stepData')}</Item>}
        {manifest.ui.length > 0 && <Item isNew={!!installed && !installed.ui.length}>{t('plugins:review.uiData')}</Item>}
        {!manifest.permissions.length && !manifest.steps.length && !manifest.ui.length && <Item>{t('plugins:review.nothing')}</Item>}
      </Group>
      {manifest.connections.length + manifest.steps.length + manifest.ui.length > 0 && (
        <Group title={t('plugins:review.adds')}>
          {manifest.connections.map((c) => <Item key={`c-${c.key}`} isNew={isNew(installed?.connections.map((x) => x.key), c.key)}>{t('plugins:review.connection', { label: c.label })}</Item>)}
          {manifest.steps.map((s) => <Item key={`s-${s.key}`} isNew={isNew(installed?.steps.map((x) => x.key), s.key)}>{t('plugins:review.step', { label: s.label })}</Item>)}
          {manifest.ui.map((u) => <Item key={`u-${u.key}`} isNew={isNew(installed?.ui.map((x) => x.key), u.key)}>{t(`plugins:slot.${SLOT_KEY[u.slot]}`, { title: u.title })}</Item>)}
        </Group>
      )}
      <p className="text-xs text-muted-foreground">{t('plugins:review.warning')}</p>
    </div>
  )
}

const PERMISSION_KEY = { 'projects:read': 'projectsRead', 'reports:read': 'reportsRead', 'reports:write': 'reportsWrite' } as const
const SLOT_KEY = { 'report.main': 'reportMain', 'report.sidebar': 'reportSidebar', 'project.tab': 'projectTab', page: 'page' } as const

const Group = ({ title, children }: { title: string; children: ReactNode }) => (
  <div>
    <h3 className="mb-1.5 text-sm font-medium">{title}</h3>
    <ul className="grid gap-1 text-[13px]">{children}</ul>
  </div>
)

function Item({ isNew, children }: { isNew?: boolean; children: ReactNode }) {
  const { t } = useTranslation(['plugins'])
  return (
    <li className="flex gap-2">
      <span aria-hidden className="text-muted-foreground">·</span>
      <span>{children}{isNew && <span className="ml-1.5 font-medium text-status-warning">{t('plugins:review.new')}</span>}</span>
    </li>
  )
}

export function ProjectsDialog({ plugin, onClose, onDone }: { plugin: PluginDto | null; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation(['plugins', 'common'])
  const [projectIds, setProjectIds] = useState<number[] | null>(null)
  useEffect(() => setProjectIds(plugin?.projectIds ?? null), [plugin])
  const save = useMutation({
    mutationFn: () => pluginConfigure(plugin!.key, { enabled: plugin!.enabled, projectIds }),
    onSuccess: () => {
      toast.success(t('common:form.saved'))
      onDone()
      onClose()
    },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })
  return (
    <Dialog open={!!plugin} onOpenChange={(o) => !o && !save.isPending && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('plugins:changeProjects')}</DialogTitle>
          <DialogDescription>{t('plugins:projectsDescription', { name: plugin?.manifest.name ?? '' })}</DialogDescription>
        </DialogHeader>
        <ProjectAccess idPrefix="plugin-projects" value={projectIds} onChange={setProjectIds} />
        <DialogFooter>
          <Button variant="ghost" disabled={save.isPending} onClick={onClose}>{t('common:actions.cancel')}</Button>
          <Button disabled={save.isPending || projectIds?.length === 0} onClick={() => save.mutate()}>{save.isPending && <Loader2 className="animate-spin" />}{t('common:actions.save')}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

/** The token and signing secret, shown exactly once. */
export function CredentialsDialog({ issued, onClose }: { issued: PluginCredentialsDto | null; onClose: () => void }) {
  const { t } = useTranslation(['plugins', 'common'])
  return (
    <Dialog open={!!issued} onOpenChange={(o) => !o && onClose()}>
      <DialogContent onInteractOutside={(e) => e.preventDefault()}>
        <DialogHeader>
          <div className="mb-2 grid size-10 place-items-center rounded-full border bg-muted/50"><KeyRound className="size-4" /></div>
          <DialogTitle>{t('plugins:credentials.title', { name: issued?.plugin.manifest.name ?? '' })}</DialogTitle>
          <DialogDescription>{t('plugins:credentials.description')}</DialogDescription>
        </DialogHeader>
        <div className="grid min-w-0 gap-4">
          <div className="grid min-w-0 gap-1.5">
            <p className="text-sm font-medium">{t('plugins:credentials.secret')}</p>
            <CopyLine value={issued?.signingSecret ?? ''} label={t('plugins:credentials.copySecret')} />
            <p className="text-xs text-muted-foreground">{t('plugins:credentials.secretHint')}</p>
          </div>
          <div className="grid min-w-0 gap-1.5">
            <p className="text-sm font-medium">{t('plugins:credentials.token')}</p>
            <CopyLine value={issued?.token ?? ''} label={t('plugins:credentials.copyToken')} />
            <p className="text-xs text-muted-foreground">{t('plugins:credentials.tokenHint')}</p>
          </div>
        </div>
        <DialogFooter><Button onClick={onClose}>{t('common:apiKey.done')}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
