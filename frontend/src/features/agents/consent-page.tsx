import { useMutation } from '@tanstack/react-query'
import { Bot, Loader2, ShieldAlert, ShieldCheck } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { errorMessage } from '@/lib/api/errors'
import { agentAccessApprove, agentAccessDeny, useAgentAccessAuthorization } from '@/lib/api/generated/agent-access/agent-access'
import { useMe } from '@/lib/session'
import { type Grant, grantValid, ScopePicker } from './scope-picker'

/**
 * Browser sign-in of an agent (ADR-0011): the user chooses what the agent may do and where, then the browser goes
 * back to the agent with a one-time code (or a refusal).
 */
export function ConsentPage({ requestId }: { requestId: string }) {
  const { t } = useTranslation(['agents', 'common'])
  const me = useMe().data
  const request = useAgentAccessAuthorization(requestId, { query: { retry: false, staleTime: Infinity } })
  const [grant, setGrant] = useState<Grant>({ scopes: [], projectIds: null })
  const [leaving, setLeaving] = useState(false)

  useEffect(() => {
    if (request.data) setGrant({ scopes: request.data.requestedScopes, projectIds: null })
  }, [request.data])

  const go = (url: string) => {
    setLeaving(true)
    window.location.assign(url)
  }
  const approve = useMutation({
    mutationFn: () => agentAccessApprove(requestId, { scopes: grant.scopes, projectIds: grant.projectIds ?? undefined }),
    onSuccess: (r) => go(r.redirectUrl),
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })
  const deny = useMutation({
    mutationFn: () => agentAccessDeny(requestId),
    onSuccess: (r) => go(r.redirectUrl),
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  if (leaving) {
    return (
      <Centered>
        <ShieldCheck className="size-8 text-muted-foreground" />
        <h1 className="text-lg font-medium">{t('agents:consent.done')}</h1>
        <p className="text-sm text-muted-foreground">{t('agents:consent.doneHint')}</p>
      </Centered>
    )
  }
  if (request.isError) {
    return (
      <Centered>
        <ShieldAlert className="size-8 text-muted-foreground" />
        <h1 className="text-lg font-medium">{t('agents:consent.expired')}</h1>
        <p className="text-sm text-muted-foreground">{t('agents:consent.expiredHint')}</p>
      </Centered>
    )
  }
  const r = request.data
  return (
    <div className="mx-auto w-full max-w-lg py-8">
      <div className="rounded-xl border bg-card">
        <div className="grid gap-5 p-6">
          {!r ? (
            <Skeleton className="h-40" />
          ) : (
            <>
              <div className="grid justify-items-center gap-3 text-center">
                <div className="grid size-12 place-items-center rounded-full border bg-muted/50"><Bot className="size-5" /></div>
                <h1 className="text-lg font-medium">{t('agents:consent.title', { client: r.clientName })}</h1>
                <p className="text-sm text-muted-foreground">
                  {t('agents:consent.actsAs', { user: me?.username ?? '', role: me ? t(`common:role.${me.role}`) : '' })}
                </p>
              </div>
              <div className="rounded-lg border bg-muted/30 p-3 text-[13px]">
                {r.loopback ? t('agents:consent.returnsLocal', { host: r.redirectHost }) : (
                  <span className="flex items-start gap-2 text-amber-600 dark:text-amber-400">
                    <ShieldAlert className="mt-0.5 size-4 shrink-0" />
                    {t('agents:consent.returnsRemote', { host: r.redirectHost })}
                  </span>
                )}
              </div>
              <ScopePicker idPrefix="consent" scopes={r.availableScopes} value={grant} onChange={setGrant} />
              <p className="text-xs text-muted-foreground">{t('agents:consent.revokeHint')}</p>
            </>
          )}
        </div>
        <div className="flex items-center justify-end gap-3 border-t bg-muted/30 px-6 py-3">
          <Button variant="outline" disabled={!r || deny.isPending || approve.isPending} onClick={() => deny.mutate()}>
            {deny.isPending && <Loader2 className="animate-spin" />}
            {t('agents:consent.deny')}
          </Button>
          <Button disabled={!r || !grantValid(grant) || approve.isPending || deny.isPending} onClick={() => approve.mutate()}>
            {approve.isPending && <Loader2 className="animate-spin" />}
            {t('agents:consent.allow')}
          </Button>
        </div>
      </div>
    </div>
  )
}

function Centered({ children }: { children: React.ReactNode }) {
  return <div className="mx-auto grid max-w-md justify-items-center gap-3 py-16 text-center">{children}</div>
}
