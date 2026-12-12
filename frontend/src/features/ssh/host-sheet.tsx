import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Loader2, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { errorMessage } from '@/lib/api/errors'
import type { SshHostDto } from '@/lib/api/generated/model'
import { sshCreate, sshDelete, sshForgetHostKey, sshUpdate } from '@/lib/api/generated/ssh/ssh'

export const invalidateSsh = (qc: ReturnType<typeof useQueryClient>) =>
  qc.invalidateQueries({ predicate: (q) => typeof q.queryKey[0] === 'string' && q.queryKey[0].startsWith('/internal/api/ssh') })

const HOST = /^[A-Za-z0-9.:[\]_-]+$/
const USER = /^[A-Za-z0-9._-]+$/

/** Create or edit an SSH host (admin). */
export function HostSheet({ open, onOpenChange, host }: { open: boolean; onOpenChange: (open: boolean) => void; host: SshHostDto | null }) {
  const { t } = useTranslation(['ssh', 'common'])
  const queryClient = useQueryClient()
  const [name, setName] = useState('')
  const [address, setAddress] = useState('')
  const [port, setPort] = useState('22')
  const [user, setUser] = useState('')
  const [touched, setTouched] = useState(false)
  const [confirm, setConfirm] = useState<'delete' | 'forget' | null>(null)

  useEffect(() => {
    if (!open) return
    setName(host?.name ?? '')
    setAddress(host?.host ?? '')
    setPort(String(host?.port ?? 22))
    setUser(host?.defaultUser ?? '')
    setTouched(false)
  }, [open, host])

  const portNumber = Number(port)
  const errors = {
    name: !name.trim() ? t('common:form.required') : undefined,
    host: !HOST.test(address.trim()) ? t('ssh:hosts.hostInvalid') : undefined,
    port: !(Number.isInteger(portNumber) && portNumber >= 1 && portNumber <= 65535) ? t('ssh:hosts.portInvalid') : undefined,
    user: !USER.test(user.trim()) ? t('ssh:hosts.userInvalid') : undefined,
  }
  const valid = Object.values(errors).every((e) => !e)

  const save = useMutation({
    mutationFn: () => {
      const body = { name: name.trim(), host: address.trim(), port: portNumber, defaultUser: user.trim() }
      return host ? sshUpdate(host.id, body) : sshCreate(body)
    },
    onSuccess: () => { toast.success(t('common:form.saved')); void invalidateSsh(queryClient); onOpenChange(false) },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  return (
    <>
      <Sheet open={open} onOpenChange={(o) => !save.isPending && onOpenChange(o)}>
        <SheetContent className="flex w-full flex-col gap-0 sm:max-w-lg">
          <SheetHeader className="border-b">
            <SheetTitle>{host ? t('ssh:hosts.editTitle', { name: host.name }) : t('ssh:hosts.create')}</SheetTitle>
            <SheetDescription>{t('ssh:hosts.sheetDescription')}</SheetDescription>
          </SheetHeader>
          <form id="ssh-host-form" className="grid flex-1 content-start gap-5 overflow-y-auto p-4" noValidate onSubmit={(e) => { e.preventDefault(); setTouched(true); if (valid) save.mutate() }}>
            <FormField id="ssh-name" label={t('ssh:hosts.name')} error={touched ? errors.name : undefined}>
              <Input id="ssh-name" value={name} placeholder="web-1 (prod)" onChange={(e) => setName(e.target.value)} />
            </FormField>
            <div className="grid grid-cols-[1fr_6rem] gap-3">
              <FormField id="ssh-host" label={t('ssh:hosts.host')} error={touched ? errors.host : undefined}>
                <Input id="ssh-host" value={address} placeholder="10.0.0.5" onChange={(e) => setAddress(e.target.value)} />
              </FormField>
              <FormField id="ssh-port" label={t('ssh:hosts.port')} error={touched ? errors.port : undefined}>
                <Input id="ssh-port" type="number" min={1} max={65535} value={port} onChange={(e) => setPort(e.target.value)} />
              </FormField>
            </div>
            <FormField id="ssh-user" label={t('ssh:hosts.user')} error={touched ? errors.user : undefined}>
              <Input id="ssh-user" value={user} placeholder="deploy" onChange={(e) => setUser(e.target.value)} />
            </FormField>
            {host && (
              <FormField id="ssh-hostkey" label={t('ssh:hosts.hostKey')} hint={host.hostKeyFingerprint ? t('ssh:hosts.hostKeyHint') : t('ssh:hosts.hostKeyNone')}>
                <div className="flex items-center gap-2">
                  <code id="ssh-hostkey" className="min-w-0 flex-1 truncate rounded-md bg-muted px-2 py-1.5 text-xs">{host.hostKeyFingerprint ?? '—'}</code>
                  {host.hostKeyFingerprint && <Button type="button" size="sm" variant="outline" onClick={() => setConfirm('forget')}>{t('ssh:hosts.forgetHostKey')}</Button>}
                </div>
              </FormField>
            )}
          </form>
          <SheetFooter className="flex-row items-center justify-between border-t">
            <div>
              {host && (
                <Button type="button" variant="ghost" size="icon" aria-label={t('common:actions.delete')} onClick={() => setConfirm('delete')} className="text-destructive hover:text-destructive">
                  <Trash2 />
                </Button>
              )}
            </div>
            <div className="flex gap-2">
              <Button type="button" variant="ghost" onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
              <Button type="submit" form="ssh-host-form" disabled={save.isPending}>
                {save.isPending && <Loader2 className="animate-spin" />}
                {host ? t('common:actions.save') : t('common:actions.create')}
              </Button>
            </div>
          </SheetFooter>
        </SheetContent>
      </Sheet>
      {host && (
        <ConfirmDialog
          open={confirm !== null}
          onOpenChange={(o) => { if (!o) setConfirm(null) }}
          title={confirm === 'forget' ? t('ssh:hosts.forgetTitle') : t('ssh:hosts.deleteTitle', { name: host.name })}
          description={confirm === 'forget' ? t('ssh:hosts.forgetDescription') : t('ssh:hosts.deleteDescription')}
          confirmLabel={confirm === 'forget' ? t('ssh:hosts.forgetHostKey') : t('common:actions.delete')}
          onConfirm={async () => {
            if (confirm === 'forget') await sshForgetHostKey(host.id)
            else { await sshDelete(host.id); onOpenChange(false) }
            await invalidateSsh(queryClient)
          }}
        />
      )}
    </>
  )
}
