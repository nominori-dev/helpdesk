import { useMutation } from '@tanstack/react-query'
import { Fingerprint, KeyRound, Loader2, LockKeyhole } from 'lucide-react'
import { type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { FormField } from '@/components/form-field'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { PasswordInput } from '@/features/users/password-input'
import { passkeysAvailable, PrfUnsupportedError } from './passkey'
import { useVault } from './use-vault'
import { WrongKeyError } from './vault'

const MIN_PASSPHRASE = 12

/**
 * Renders [children] only while the user's browser vault is unlocked; otherwise offers to create or unlock it
 * (ADR-0007). [purpose] says what the vault is needed for.
 */
export function VaultGate({ purpose, children }: { purpose: string; children: ReactNode }) {
  const { state } = useVault()
  if (state.status === 'unlocked') return <>{children}</>
  if (state.status === 'loading') return <Skeleton className="h-48 w-full rounded-xl" />
  return (
    <section className="mx-auto grid max-w-md gap-4 rounded-xl border bg-card p-6">
      <div className="flex items-center gap-3">
        <span className="flex size-9 items-center justify-center rounded-full bg-muted"><LockKeyhole className="size-4" /></span>
        <div>
          <h2 className="font-medium">{state.status === 'absent' ? <SetupTitle /> : <UnlockTitle />}</h2>
          <p className="text-[13px] text-muted-foreground">{purpose}</p>
        </div>
      </div>
      {state.status === 'absent' ? <Setup /> : <Unlock method={state.method} />}
    </section>
  )
}

function SetupTitle() {
  const { t } = useTranslation('vault')
  return <>{t('setupTitle')}</>
}

function UnlockTitle() {
  const { t } = useTranslation('vault')
  return <>{t('unlockTitle')}</>
}

function Setup() {
  const { t } = useTranslation(['vault', 'common'])
  const { vault } = useVault()
  const [mode, setMode] = useState<'passkey' | 'passphrase'>(passkeysAvailable() ? 'passkey' : 'passphrase')
  const [passphrase, setPassphrase] = useState('')
  const [confirm, setConfirm] = useState('')
  const [touched, setTouched] = useState(false)
  const [error, setError] = useState<string>()

  const create = useMutation({
    mutationFn: async () => {
      setError(undefined)
      if (mode === 'passkey') await vault!.createWithPasskey()
      else await vault!.createWithPassphrase(passphrase)
    },
    onError: (e) => {
      if (e instanceof PrfUnsupportedError) {
        setMode('passphrase')
        setError(t('vault:prfUnsupported'))
      } else if (e instanceof DOMException && e.name === 'NotAllowedError') {
        setError(t('vault:passkeyCancelled'))
      } else setError(e instanceof Error ? e.message : t('common:state.error'))
    },
  })

  const tooShort = passphrase.length < MIN_PASSPHRASE
  const mismatch = passphrase !== confirm

  return (
    <div className="grid gap-4">
      <p className="text-[13px] text-muted-foreground">{t('vault:setupDescription')}</p>
      {mode === 'passkey' ? (
        <>
          <Button onClick={() => create.mutate()} disabled={create.isPending}>
            {create.isPending ? <Loader2 className="animate-spin" /> : <Fingerprint />}
            {t('vault:createWithPasskey')}
          </Button>
          <Button variant="ghost" size="sm" onClick={() => { setMode('passphrase'); setError(undefined) }}>{t('vault:usePassphrase')}</Button>
        </>
      ) : (
        <form className="grid gap-3" noValidate onSubmit={(e) => { e.preventDefault(); setTouched(true); if (!tooShort && !mismatch) create.mutate() }}>
          <FormField id="vault-pass" label={t('vault:passphrase')} hint={t('vault:passphraseHint', { count: MIN_PASSPHRASE })} error={touched && tooShort ? t('vault:passphraseTooShort', { count: MIN_PASSPHRASE }) : undefined}>
            <PasswordInput id="vault-pass" autoComplete="new-password" value={passphrase} onChange={(e) => setPassphrase(e.target.value)} />
          </FormField>
          <FormField id="vault-pass-confirm" label={t('vault:passphraseConfirm')} error={touched && mismatch ? t('vault:mismatch') : undefined}>
            <PasswordInput id="vault-pass-confirm" autoComplete="new-password" value={confirm} onChange={(e) => setConfirm(e.target.value)} />
          </FormField>
          <Button type="submit" disabled={create.isPending}>
            {create.isPending ? <Loader2 className="animate-spin" /> : <KeyRound />}
            {t('vault:createWithPassphrase')}
          </Button>
          {passkeysAvailable() && (
            <Button type="button" variant="ghost" size="sm" onClick={() => { setMode('passkey'); setError(undefined) }}>{t('vault:usePasskey')}</Button>
          )}
        </form>
      )}
      {error && <p role="alert" className="text-[13px] text-status-failed">{error}</p>}
      <p className="text-xs text-muted-foreground">{t('vault:browserOnly')}</p>
    </div>
  )
}

function Unlock({ method }: { method?: 'passkey' | 'passphrase' }) {
  const { t } = useTranslation(['vault', 'common'])
  const { vault } = useVault()
  const [passphrase, setPassphrase] = useState('')
  const [error, setError] = useState<string>()

  const unlock = useMutation({
    mutationFn: async () => {
      setError(undefined)
      if (method === 'passkey') await vault!.unlockWithPasskey()
      else await vault!.unlockWithPassphrase(passphrase)
    },
    onSuccess: () => setPassphrase(''),
    onError: (e) => {
      if (e instanceof WrongKeyError) setError(t('vault:wrongKey'))
      else if (e instanceof DOMException && e.name === 'NotAllowedError') setError(t('vault:passkeyCancelled'))
      else setError(e instanceof Error ? e.message : t('common:state.error'))
    },
  })

  return (
    <form className="grid gap-3" noValidate onSubmit={(e) => { e.preventDefault(); unlock.mutate() }}>
      {method === 'passphrase' && (
        <FormField id="vault-unlock" label={t('vault:passphrase')}>
          <PasswordInput id="vault-unlock" autoComplete="current-password" autoFocus value={passphrase} onChange={(e) => setPassphrase(e.target.value)} />
        </FormField>
      )}
      <Button type="submit" disabled={unlock.isPending || (method === 'passphrase' && !passphrase)}>
        {unlock.isPending ? <Loader2 className="animate-spin" /> : method === 'passkey' ? <Fingerprint /> : <KeyRound />}
        {method === 'passkey' ? t('vault:unlockWithPasskey') : t('vault:unlock')}
      </Button>
      {error && <p role="alert" className="text-[13px] text-status-failed">{error}</p>}
    </form>
  )
}
