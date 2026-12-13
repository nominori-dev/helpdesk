import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Bot, Check, Copy, KeyRound, Loader2, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { FormField } from '@/components/form-field'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { errorMessage } from '@/lib/api/errors'
import {
  agentAccessCreate, agentAccessRevoke, getAgentAccessListQueryKey, useAgentAccessList, useAgentAccessScopes,
} from '@/lib/api/generated/agent-access/agent-access'
import type { AccessTokenDto, IssuedTokenDto } from '@/lib/api/generated/model'
import { useProjectList } from '@/lib/api/generated/project/project'
import { type Grant, grantValid, ScopePicker } from './scope-picker'

/** The MCP endpoint as agents reach it: the same origin as this web UI (ADR-0011). */
export const mcpUrl = () => `${window.location.origin}/mcp`

/** `claude mcp add` for the browser sign-in, or with a personal token in a header. */
export const claudeCommand = (token?: string) =>
  token
    ? `claude mcp add --transport http helpdesk ${mcpUrl()} --header "Authorization: Bearer ${token}"`
    : `claude mcp add --transport http helpdesk ${mcpUrl()}`

/** Settings: connect AI agents over MCP, and manage the tokens and sign-ins they hold. */
export function AgentsCard() {
  const { t, i18n } = useTranslation(['agents', 'common'])
  const queryClient = useQueryClient()
  const tokens = useAgentAccessList()
  const projects = useProjectList()
  const [creating, setCreating] = useState(false)
  const [issued, setIssued] = useState<IssuedTokenDto | null>(null)
  const [revoking, setRevoking] = useState<AccessTokenDto | null>(null)

  const revoke = useMutation({
    mutationFn: (id: number) => agentAccessRevoke(id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: getAgentAccessListQueryKey() })
      toast.success(t('agents:tokens.revoked'))
      setRevoking(null)
    },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  const date = (iso?: string | null) => (iso ? new Date(iso).toLocaleDateString(i18n.language) : null)
  const projectNames = (ids?: number[] | null) =>
    ids == null ? t('agents:grant.allProjects') : ids.map((id) => projects.data?.find((p) => p.id === id)?.name ?? `#${id}`).join(', ')

  return (
    <section className="rounded-xl border bg-card">
      <div className="p-5">
        <div className="flex items-start justify-between gap-4">
          <div>
            <h2 className="flex items-center gap-2 font-medium"><Bot className="size-4" />{t('agents:title')}</h2>
            <p className="mt-1 mb-4 text-[13px] text-muted-foreground">{t('agents:description')}</p>
          </div>
          <Button size="sm" variant="outline" onClick={() => setCreating(true)}><Plus />{t('agents:tokens.create')}</Button>
        </div>

        <div className="grid min-w-0 gap-3 rounded-lg border bg-muted/30 p-4">
          <p className="text-sm font-medium">{t('agents:connect.title')}</p>
          <p className="text-[13px] text-muted-foreground">{t('agents:connect.claudeCode')}</p>
          <CopyLine value={claudeCommand()} label={t('agents:connect.copyCommand')} />
          <p className="text-[13px] text-muted-foreground">{t('agents:connect.other')}</p>
          <CopyLine value={mcpUrl()} label={t('agents:connect.copyUrl')} />
        </div>

        <h3 className="mt-5 mb-2 text-sm font-medium">{t('agents:tokens.title')}</h3>
        {tokens.data?.length === 0 && <p className="text-[13px] text-muted-foreground">{t('agents:tokens.empty')}</p>}
        <ul className="grid gap-2">
          {tokens.data?.map((tk) => (
            <li key={tk.id} className="flex items-start gap-3 rounded-lg border p-3">
              <KeyRound className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="truncate font-medium">{tk.name}</span>
                  <Badge variant="secondary">{t(`agents:kind.${tk.kind}`)}</Badge>
                  <code className="text-xs text-muted-foreground">{tk.tokenHint}…</code>
                </div>
                <p className="mt-1 font-mono text-xs">{tk.scopes.join(' ')}</p>
                <p className="mt-0.5 text-xs text-muted-foreground">
                  {projectNames(tk.projectIds)}
                  {' · '}
                  {tk.lastUsedAt ? t('agents:tokens.lastUsed', { date: date(tk.lastUsedAt) }) : t('agents:tokens.neverUsed')}
                  {' · '}
                  {tk.expiresAt ? t('agents:tokens.expires', { date: date(tk.expiresAt) }) : t('agents:tokens.noExpiry')}
                </p>
              </div>
              <Button variant="ghost" size="icon" className="size-8" aria-label={t('agents:tokens.revoke')} onClick={() => setRevoking(tk)}>
                <Trash2 />
              </Button>
            </li>
          ))}
        </ul>
      </div>

      <CreateTokenDialog open={creating} onOpenChange={setCreating} onCreated={(i) => { setIssued(i); setCreating(false) }} />
      <IssuedTokenDialog issued={issued} onClose={() => setIssued(null)} />
      <ConfirmDialog
        open={!!revoking}
        onOpenChange={(o) => !o && setRevoking(null)}
        title={t('agents:tokens.revokeTitle', { name: revoking?.name ?? '' })}
        description={t('agents:tokens.revokeDescription')}
        confirmLabel={t('agents:tokens.revoke')}
        destructive
        onConfirm={() => (revoking ? revoke.mutateAsync(revoking.id) : Promise.resolve())}
      />
    </section>
  )
}

function CopyLine({ value, label }: { value: string; label: string }) {
  const [copied, setCopied] = useState(false)
  return (
    <div className="flex w-full min-w-0 items-center gap-2 rounded-md border bg-background p-1 pl-3">
      <code className="min-w-0 flex-1 overflow-x-auto font-mono text-xs whitespace-nowrap">{value}</code>
      <Button
        size="icon" variant="ghost" className="size-7 shrink-0" aria-label={label}
        onClick={async () => { await navigator.clipboard.writeText(value); setCopied(true); window.setTimeout(() => setCopied(false), 1600) }}
      >
        {copied ? <Check /> : <Copy />}
      </Button>
    </div>
  )
}

const EXPIRY = ['30', '90', '365', 'never'] as const

function CreateTokenDialog({ open, onOpenChange, onCreated }: { open: boolean; onOpenChange: (o: boolean) => void; onCreated: (i: IssuedTokenDto) => void }) {
  const { t } = useTranslation(['agents', 'common'])
  const queryClient = useQueryClient()
  const scopes = useAgentAccessScopes()
  const [name, setName] = useState('')
  const [expiry, setExpiry] = useState<(typeof EXPIRY)[number]>('90')
  const [grant, setGrant] = useState<Grant>({ scopes: ['reports:read', 'telemetry:read'], projectIds: null })
  const [touched, setTouched] = useState(false)

  const create = useMutation({
    mutationFn: () => agentAccessCreate({
      name: name.trim(), scopes: grant.scopes, projectIds: grant.projectIds ?? undefined,
      expiresInDays: expiry === 'never' ? undefined : Number(expiry),
    }),
    onSuccess: (issued) => {
      void queryClient.invalidateQueries({ queryKey: getAgentAccessListQueryKey() })
      setName('')
      setTouched(false)
      onCreated(issued)
    },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  const submit = () => {
    setTouched(true)
    if (name.trim() && grantValid(grant)) create.mutate()
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>{t('agents:create.title')}</DialogTitle>
          <DialogDescription>{t('agents:create.description')}</DialogDescription>
        </DialogHeader>
        <form id="create-token" className="grid gap-5" onSubmit={(e) => { e.preventDefault(); submit() }} noValidate>
          <FormField id="token-name" label={t('agents:create.name')} error={touched && !name.trim() ? t('common:form.required') : undefined}>
            <Input id="token-name" value={name} placeholder={t('agents:create.namePlaceholder')} onChange={(e) => setName(e.target.value)} maxLength={150} />
          </FormField>
          <ScopePicker idPrefix="create" scopes={scopes.data ?? []} value={grant} onChange={setGrant} />
          <FormField id="token-expiry" label={t('agents:create.expiry')} className="max-w-xs">
            <Select value={expiry} onValueChange={(v) => setExpiry(v as (typeof EXPIRY)[number])}>
              <SelectTrigger id="token-expiry" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>{EXPIRY.map((e) => <SelectItem key={e} value={e}>{t(`agents:create.expiryOption.${e}`)}</SelectItem>)}</SelectContent>
            </Select>
          </FormField>
        </form>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
          <Button type="submit" form="create-token" disabled={create.isPending || (touched && !grantValid(grant))}>
            {create.isPending && <Loader2 className="animate-spin" />}
            {t('agents:create.submit')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function IssuedTokenDialog({ issued, onClose }: { issued: IssuedTokenDto | null; onClose: () => void }) {
  const { t } = useTranslation(['agents', 'common'])
  return (
    <Dialog open={!!issued} onOpenChange={(o) => !o && onClose()}>
      <DialogContent onInteractOutside={(e) => e.preventDefault()}>
        <DialogHeader>
          <div className="mb-2 grid size-10 place-items-center rounded-full border bg-muted/50"><KeyRound className="size-4" /></div>
          <DialogTitle>{t('agents:issued.title', { name: issued?.accessToken.name ?? '' })}</DialogTitle>
          <DialogDescription>{t('agents:issued.description')}</DialogDescription>
        </DialogHeader>
        <div className="grid min-w-0 gap-3">
          <CopyLine value={issued?.token ?? ''} label={t('agents:issued.copyToken')} />
          <p className="text-[13px] text-muted-foreground">{t('agents:issued.claudeCode')}</p>
          <CopyLine value={claudeCommand(issued?.token)} label={t('agents:connect.copyCommand')} />
        </div>
        <DialogFooter>
          <Button onClick={onClose}>{t('common:actions.close')}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
