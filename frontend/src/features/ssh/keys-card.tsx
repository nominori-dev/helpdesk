import { Check, Copy, KeyRound, Loader2, Plus, Trash2, Upload } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'
import { useVault } from '@/features/vault/use-vault'
import { fingerprint, generateKey, importOpenSshKey, KEY_TYPE, type NewKey, UnsupportedKeyError } from './keys'

/** SSH keys in this browser's vault: generate, import, copy the public key, remove (ADR-0009). */
export function KeysCard() {
  const { t } = useTranslation(['ssh', 'common'])
  const { vault, state } = useVault()
  const keys = state.entries.filter((e) => e.kind === 'ssh-key')
  const [dialog, setDialog] = useState<'generate' | 'import' | null>(null)
  const [removing, setRemoving] = useState<{ id: string; label: string } | null>(null)

  return (
    <section className="grid gap-3 rounded-xl border bg-card p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="font-medium">{t('ssh:keys.title')}</h2>
          <p className="text-[13px] text-muted-foreground">{t('ssh:keys.description')}</p>
        </div>
        <div className="flex gap-2">
          <Button size="sm" variant="outline" onClick={() => setDialog('import')}><Upload />{t('ssh:keys.import')}</Button>
          <Button size="sm" onClick={() => setDialog('generate')}><Plus />{t('ssh:keys.generate')}</Button>
        </div>
      </div>
      {keys.length === 0 ? (
        <p className="rounded-lg border border-dashed p-4 text-center text-[13px] text-muted-foreground">{t('ssh:keys.empty')}</p>
      ) : (
        <ul className="divide-y rounded-lg border">
          {keys.map((k) => (
            <li key={k.id} className="flex items-center gap-3 px-3 py-2">
              <KeyRound className="size-4 shrink-0 text-muted-foreground" />
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium">{k.label}</p>
                <p className="truncate font-mono text-xs text-muted-foreground">{k.info.fingerprint}</p>
              </div>
              <CopyButton text={k.info.publicKey ?? ''} label={t('ssh:keys.copyPublic')} />
              <Button size="icon" variant="ghost" aria-label={t('common:actions.delete')} className="text-destructive hover:text-destructive" onClick={() => setRemoving({ id: k.id, label: k.label })}>
                <Trash2 />
              </Button>
            </li>
          ))}
        </ul>
      )}
      <AddKeyDialog
        mode={dialog}
        onClose={() => setDialog(null)}
        onAdd={async (label, key) => {
          await vault!.addPrivateKey('ssh-key', label, key.privateKey, {
            type: KEY_TYPE, publicKey: key.publicKey, fingerprint: await fingerprint(key.publicKey),
          })
        }}
      />
      <ConfirmDialog
        open={removing !== null}
        onOpenChange={(o) => { if (!o) setRemoving(null) }}
        title={t('ssh:keys.removeTitle', { name: removing?.label ?? '' })}
        description={t('ssh:keys.removeDescription')}
        confirmLabel={t('common:actions.delete')}
        onConfirm={() => vault!.remove(removing!.id)}
      />
    </section>
  )
}

function AddKeyDialog({ mode, onClose, onAdd }: {
  mode: 'generate' | 'import' | null
  onClose: () => void
  onAdd: (label: string, key: NewKey) => Promise<void>
}) {
  const { t } = useTranslation(['ssh', 'common'])
  const [label, setLabel] = useState('')
  const [pem, setPem] = useState('')
  const [error, setError] = useState<string>()
  const [busy, setBusy] = useState(false)
  const [created, setCreated] = useState<string | null>(null)

  const reset = () => { setLabel(''); setPem(''); setError(undefined); setCreated(null); onClose() }

  const submit = async () => {
    setError(undefined)
    if (!label.trim()) { setError(t('common:form.required')); return }
    setBusy(true)
    try {
      const key = mode === 'generate' ? await generateKey(label.trim().replace(/\s+/g, '-')) : await importOpenSshKey(pem)
      await onAdd(label.trim(), key)
      setPem('')
      setCreated(key.publicKey)
    } catch (e) {
      if (e instanceof UnsupportedKeyError) setError(e.message === 'encrypted' ? t('ssh:keys.importEncrypted') : t('ssh:keys.importUnsupported'))
      else setError(t('common:state.error'))
    } finally {
      setBusy(false)
    }
  }

  const readFile = async (file: File | undefined) => {
    if (!file) return
    setPem(await file.text())
    if (!label.trim()) setLabel(file.name)
  }

  return (
    <Dialog open={mode !== null} onOpenChange={(o) => { if (!o && !busy) reset() }}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{mode === 'import' ? t('ssh:keys.importTitle') : t('ssh:keys.generateTitle')}</DialogTitle>
          <DialogDescription>{created ? t('ssh:keys.authorize') : mode === 'import' ? t('ssh:keys.importDescription') : t('ssh:keys.generateDescription')}</DialogDescription>
        </DialogHeader>
        {created ? (
          <div className="flex items-start gap-2">
            <code className="min-w-0 flex-1 break-all rounded-md bg-muted px-2 py-1.5 text-xs">{created}</code>
            <CopyButton text={created} label={t('ssh:keys.copyPublic')} />
          </div>
        ) : (
          <form id="ssh-key-form" className="grid gap-4" onSubmit={(e) => { e.preventDefault(); void submit() }}>
            <FormField id="ssh-key-label" label={t('ssh:keys.label')} error={error}>
              <Input id="ssh-key-label" autoFocus value={label} placeholder={t('ssh:keys.labelPlaceholder')} onChange={(e) => setLabel(e.target.value)} />
            </FormField>
            {mode === 'import' && (
              <FormField id="ssh-key-pem" label={t('ssh:keys.privateKey')} hint={t('ssh:keys.importHint')}>
                <Textarea id="ssh-key-pem" rows={6} className="font-mono text-xs" spellCheck={false} autoComplete="off" value={pem} placeholder="-----BEGIN OPENSSH PRIVATE KEY-----" onChange={(e) => setPem(e.target.value)} />
                <Input type="file" aria-label={t('ssh:keys.chooseFile')} onChange={(e) => void readFile(e.target.files?.[0])} />
              </FormField>
            )}
          </form>
        )}
        <DialogFooter>
          {created ? (
            <Button onClick={reset}>{t('common:actions.close')}</Button>
          ) : (
            <>
              <Button variant="ghost" disabled={busy} onClick={reset}>{t('common:actions.cancel')}</Button>
              <Button type="submit" form="ssh-key-form" disabled={busy || (mode === 'import' && !pem.trim())}>
                {busy && <Loader2 className="animate-spin" />}
                {mode === 'import' ? t('ssh:keys.import') : t('ssh:keys.generate')}
              </Button>
            </>
          )}
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function CopyButton({ text, label }: { text: string; label: string }) {
  const { t } = useTranslation('ssh')
  const [copied, setCopied] = useState(false)
  return (
    <Button
      size="icon" variant="ghost" aria-label={label}
      onClick={async () => {
        await navigator.clipboard.writeText(text)
        setCopied(true)
        toast.success(t('keys.copied'))
        setTimeout(() => setCopied(false), 1500)
      }}
    >
      {copied ? <Check /> : <Copy />}
    </Button>
  )
}
