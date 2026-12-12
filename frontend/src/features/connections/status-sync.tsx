import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Copy, Loader2, RefreshCcw, Webhook } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ActionResultBanner } from '@/components/action-result'
import { FormField } from '@/components/form-field'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { errorMessage } from '@/lib/api/errors'
import {
  getIssueSyncWebhookQueryKey, issueSyncDisable, issueSyncRegister, useIssueSyncWebhook,
} from '@/lib/api/generated/issue-sync/issue-sync'
import type { ActionResult, ConnectionDto } from '@/lib/api/generated/model'

/**
 * Two-way issue status sync of a GitHub/GitLab connection (ADR-0006): shows whether it is on and the webhook URL,
 * registers the webhook on a repository/project, or turns sync off.
 */
export function StatusSync({ connection }: { connection: ConnectionDto }) {
  const { t } = useTranslation(['connections', 'common'])
  const queryClient = useQueryClient()
  const { data } = useIssueSyncWebhook(connection.id)
  const [project, setProject] = useState('')
  const [result, setResult] = useState<ActionResult | null>(null)
  const refresh = () => queryClient.invalidateQueries({ queryKey: getIssueSyncWebhookQueryKey(connection.id) })

  const register = useMutation({
    mutationFn: () => issueSyncRegister(connection.id, { project: project.trim() }),
    onMutate: () => setResult(null),
    onSuccess: (r) => { setResult(r); void refresh() },
    onError: (e) => setResult({ success: false, message: errorMessage(e, t('common:state.error')), retryable: false }),
  })
  const disable = useMutation({
    mutationFn: () => issueSyncDisable(connection.id),
    onSuccess: () => { setResult(null); void refresh(); toast.success(t('connections:sync.disabled')) },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  if (!data?.supported) return null
  const placeholder = connection.type === 'GITLAB' ? 'group/project' : 'owner/name'

  return (
    <section className="grid gap-3 rounded-lg border p-3" aria-labelledby="status-sync-title">
      <div className="flex items-center justify-between gap-2">
        <h3 id="status-sync-title" className="flex items-center gap-2 text-sm font-medium">
          <RefreshCcw className="size-4" />
          {t('connections:sync.title')}
        </h3>
        <Badge variant={data.enabled ? 'default' : 'outline'}>
          {data.enabled ? t('connections:sync.on') : t('connections:sync.off')}
        </Badge>
      </div>
      <p className="text-[13px] text-muted-foreground">{t('connections:sync.description')}</p>
      {data.url ? (
        <div className="flex items-center gap-2">
          <code className="min-w-0 flex-1 truncate rounded-md bg-muted px-2 py-1.5 text-xs">{data.url}</code>
          <Button
            type="button" variant="ghost" size="icon" aria-label={t('connections:sync.copyUrl')}
            onClick={async () => { await navigator.clipboard.writeText(data.url!); toast.success(t('connections:sync.copied')) }}
          >
            <Copy />
          </Button>
        </div>
      ) : (
        <p className="text-[13px] text-status-failed">{t('connections:sync.noPublicUrl')}</p>
      )}
      <FormField id="sync-project" label={connection.type === 'GITLAB' ? t('connections:sync.gitlabProject') : t('connections:sync.githubRepo')}>
        <div className="flex gap-2">
          <Input id="sync-project" value={project} placeholder={placeholder} onChange={(e) => setProject(e.target.value)} />
          <Button type="button" variant="outline" disabled={!data.url || !project.trim() || register.isPending} onClick={() => register.mutate()}>
            {register.isPending ? <Loader2 className="animate-spin" /> : <Webhook />}
            {t('connections:sync.register')}
          </Button>
        </div>
      </FormField>
      <p className="text-xs text-muted-foreground">{t('connections:sync.manualHint')}</p>
      <ActionResultBanner result={result} />
      {data.enabled && (
        <Button type="button" variant="ghost" size="sm" className="justify-self-start" disabled={disable.isPending} onClick={() => disable.mutate()}>
          {t('connections:sync.disable')}
        </Button>
      )}
    </section>
  )
}
