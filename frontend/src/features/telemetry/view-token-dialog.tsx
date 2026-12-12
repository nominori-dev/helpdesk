import { Check, Copy, KeyRound, LockKeyhole } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { useVault } from '@/features/vault/use-vault'

/** Shows a new OTLP viewer token once; it can be copied for colleagues or saved straight into the vault. */
export function ViewTokenDialog({ token, source, onClose }: { token: string | null; source: { id: number; name: string } | null; onClose: () => void }) {
  const { t } = useTranslation(['telemetry', 'common'])
  const { vault, state } = useVault()
  const [copied, setCopied] = useState(false)
  const [saved, setSaved] = useState(false)

  const save = async () => {
    if (!vault || !token || !source) return
    await vault.addSecret('telemetry-token', source.name, token, { sourceId: String(source.id) })
    setSaved(true)
    toast.success(t('telemetry:token.savedToVault'))
  }

  return (
    <Dialog open={!!token} onOpenChange={(o) => { if (!o) { setCopied(false); setSaved(false); onClose() } }}>
      <DialogContent onInteractOutside={(e) => e.preventDefault()}>
        <DialogHeader>
          <div className="mb-2 grid size-10 place-items-center rounded-full border bg-muted/50"><KeyRound className="size-4" /></div>
          <DialogTitle>{t('telemetry:token.title', { name: source?.name ?? '' })}</DialogTitle>
          <DialogDescription>{t('telemetry:token.description')}</DialogDescription>
        </DialogHeader>
        <div className="flex items-center gap-2">
          <code className="min-w-0 flex-1 truncate rounded-md bg-muted px-2 py-1.5 text-xs">{token}</code>
          <Button
            variant="ghost" size="icon" aria-label={t('telemetry:token.copy')}
            onClick={async () => { await navigator.clipboard.writeText(token ?? ''); setCopied(true) }}
          >
            {copied ? <Check /> : <Copy />}
          </Button>
        </div>
        <DialogFooter>
          {state.status === 'unlocked' ? (
            <Button variant="outline" disabled={saved} onClick={() => void save()}>
              <LockKeyhole />
              {saved ? t('telemetry:token.savedToVault') : t('telemetry:token.saveToVault')}
            </Button>
          ) : (
            <p className="mr-auto text-xs text-muted-foreground">{t('telemetry:token.vaultLocked')}</p>
          )}
          <Button onClick={onClose}>{t('common:actions.close')}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
