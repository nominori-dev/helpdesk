import { KeyRound, Lock, ScrollText, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { Button } from '@/components/ui/button'
import { formatDateTime } from '@/lib/format'
import { useVault } from './use-vault'
import { VaultGate } from './vault-gate'

/** Settings card: the browser vault's entries, lock now, and deleting the vault from this browser. */
export function VaultCard() {
  const { t, i18n } = useTranslation(['vault', 'common'])
  const { vault, state } = useVault()
  const [confirmDestroy, setConfirmDestroy] = useState(false)
  const [removing, setRemoving] = useState<{ id: string; label: string } | null>(null)

  return (
    <section className="rounded-xl border bg-card">
      <div className="p-5">
        <h2 className="font-medium">{t('vault:title')}</h2>
        <p className="mt-1 mb-4 text-[13px] text-muted-foreground">{t('vault:description')}</p>
        <VaultGate purpose={t('vault:settingsPurpose')}>
          {state.entries.length === 0 ? (
            <p className="text-[13px] text-muted-foreground">{t('vault:empty')}</p>
          ) : (
            <ul className="divide-y rounded-lg border">
              {state.entries.map((e) => (
                <li key={e.id} className="flex items-center gap-3 px-3 py-2 text-[13px]">
                  {e.kind === 'ssh-key' ? <KeyRound className="size-4 text-muted-foreground" /> : <ScrollText className="size-4 text-muted-foreground" />}
                  <span className="min-w-0 flex-1 truncate">{e.label}</span>
                  <span className="text-muted-foreground">{t(`vault:kind.${e.kind}`)}</span>
                  <span className="hidden text-muted-foreground sm:inline">{formatDateTime(e.createdAt, i18n.language)}</span>
                  <Button variant="ghost" size="icon" aria-label={t('common:actions.delete')} onClick={() => setRemoving({ id: e.id, label: e.label })}>
                    <Trash2 />
                  </Button>
                </li>
              ))}
            </ul>
          )}
        </VaultGate>
      </div>
      {state.status !== 'absent' && state.status !== 'loading' && (
        <div className="flex items-center justify-end gap-3 border-t bg-muted/30 px-5 py-3">
          <Button variant="ghost" size="sm" className="text-destructive hover:text-destructive" onClick={() => setConfirmDestroy(true)}>
            {t('vault:destroy')}
          </Button>
          {state.status === 'unlocked' && (
            <Button variant="outline" size="sm" onClick={() => vault?.lock()}>
              <Lock />
              {t('vault:lock')}
            </Button>
          )}
        </div>
      )}
      <ConfirmDialog
        open={confirmDestroy}
        onOpenChange={setConfirmDestroy}
        title={t('vault:destroyTitle')}
        description={t('vault:destroyDescription')}
        confirmLabel={t('vault:destroy')}
        onConfirm={async () => {
          await vault?.destroy()
          toast.success(t('vault:destroyed'))
        }}
      />
      <ConfirmDialog
        open={!!removing}
        onOpenChange={(o) => !o && setRemoving(null)}
        title={t('vault:removeTitle', { label: removing?.label ?? '' })}
        description={t('vault:removeDescription')}
        confirmLabel={t('common:actions.delete')}
        onConfirm={async () => {
          if (removing) await vault?.remove(removing.id)
          setRemoving(null)
        }}
      />
    </section>
  )
}
