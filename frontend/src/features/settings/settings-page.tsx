import { useMutation } from '@tanstack/react-query'
import { Check, Loader2, Monitor, Moon, Sun } from 'lucide-react'
import { motion } from 'motion/react'
import { Fragment, type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { FormField } from '@/components/form-field'
import { HiddenItems } from '@/components/hidden-items'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { AgentsCard } from '@/features/agents/agents-card'
import { sectionLabel } from '@/features/layout/labels'
import { LayoutsCard } from '@/features/layout/layouts-card'
import { CUSTOMIZE_NS } from '@/features/layout/namespaces'
import { MIN_PASSWORD, PasswordInput } from '@/features/users/password-input'
import { VaultCard } from '@/features/vault/vault-card'
import { isLanguage, LANGUAGE_NAMES, LANGUAGES } from '@/i18n'
import { errorMessage } from '@/lib/api/errors'
import { ApiError } from '@/lib/api/http'
import { meChangePassword } from '@/lib/api/generated/me/me'
import type { SettingsSpecOrderItem } from '@/lib/api/generated/model'
import { useLayoutSpec } from '@/lib/layout'
import { spring } from '@/lib/motion'
import { useMe, usePreferenceActions } from '@/lib/session'
import { type Palette, PALETTES, type ThemePreference, useTheme } from '@/lib/theme'
import { cn } from '@/lib/utils'

export function SettingsPage() {
  const { t, i18n } = useTranslation(CUSTOMIZE_NS)
  const me = useMe().data
  const theme = useTheme()
  const { setTheme, setLanguage, setPalette } = usePreferenceActions()

  const themes: { value: ThemePreference; label: string; icon: ReactNode }[] = [
    { value: 'system', label: t('common:theme.system'), icon: <Monitor className="size-4" /> },
    { value: 'light', label: t('common:theme.light'), icon: <Sun className="size-4" /> },
    { value: 'dark', label: t('common:theme.dark'), icon: <Moon className="size-4" /> },
  ]

  const layout = useLayoutSpec().settings
  const [revealed, setRevealed] = useState(false)
  const hidden = layout.order.filter((s) => layout.hidden.includes(s))

  const sections: Record<SettingsSpecOrderItem, ReactNode> = {
    PROFILE: (
        <Card title={t('settings:profile.title')} description={t('settings:profile.description')}>
          <dl className="grid max-w-md grid-cols-[auto_1fr] gap-x-8 gap-y-2 text-sm">
            <dt className="text-muted-foreground">{t('settings:profile.username')}</dt>
            <dd className="font-medium">{me?.username}</dd>
            <dt className="text-muted-foreground">{t('settings:profile.role')}</dt>
            <dd>{me ? t(`common:role.${me.role}`) : ''}</dd>
          </dl>
        </Card>
    ),
    APPEARANCE: (
        <Card title={t('settings:appearance.title')} description={t('settings:appearance.description')}>
          <div className="grid gap-6">
            <div role="radiogroup" aria-label={t('common:userMenu.theme')} className="grid max-w-lg grid-cols-3 gap-3">
              {themes.map((option) => {
                const active = theme.preference === option.value
                return (
                  <button key={option.value} type="button" role="radio" aria-checked={active} onClick={() => setTheme(option.value)} className="group grid gap-2 text-left">
                    <ThemePreview mode={option.value} active={active} />
                    <span className={cn('flex items-center gap-1.5 text-[13px]', active ? 'text-foreground' : 'text-muted-foreground group-hover:text-foreground')}>
                      {option.icon}
                      {option.label}
                    </span>
                  </button>
                )
              })}
            </div>
            <div>
              <p className="mb-2 text-sm font-medium">{t('settings:appearance.accent')}</p>
              <div role="radiogroup" aria-label={t('settings:appearance.accent')} className="flex flex-wrap gap-2">
                {(Object.keys(PALETTES) as Palette[]).map((p) => {
                  const active = theme.palette === p
                  return (
                    <button
                      key={p}
                      type="button"
                      role="radio"
                      aria-checked={active}
                      aria-label={t(`settings:palette.${p}`)}
                      title={t(`settings:palette.${p}`)}
                      onClick={() => setPalette(p)}
                      className="relative grid size-8 place-items-center rounded-full outline-none focus-visible:ring-2 focus-visible:ring-ring"
                      style={{ backgroundColor: PALETTES[p] }}
                    >
                      {active && (
                        <motion.span layoutId="accent-ring" transition={spring.layout} className="absolute -inset-1 rounded-full border-2" style={{ borderColor: PALETTES[p] }} />
                      )}
                      {active && <Check className="size-4 text-white" />}
                    </button>
                  )
                })}
              </div>
            </div>
            <FormField id="settings-language" label={t('common:userMenu.language')} className="max-w-xs">
              <Select value={i18n.language} onValueChange={(v) => isLanguage(v) && setLanguage(v)}>
                <SelectTrigger id="settings-language" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>{LANGUAGES.map((l) => <SelectItem key={l} value={l}>{LANGUAGE_NAMES[l]}</SelectItem>)}</SelectContent>
              </Select>
            </FormField>
          </div>
        </Card>
    ),
    LAYOUTS: <LayoutsCard />,
    PASSWORD: <PasswordCard />,
    VAULT: <VaultCard />,
    AGENTS: <AgentsCard />,
  }

  return (
    <>
      <PageHeader title={t('settings:title')} description={t('settings:description')} />
      <div className="grid min-w-0 grid-cols-[minmax(0,1fr)] gap-6">
        {layout.order.filter((s) => revealed || !hidden.includes(s)).map((s) => <Fragment key={s}>{sections[s]}</Fragment>)}
        <HiddenItems labels={hidden.map((s) => sectionLabel(t, s))} revealed={revealed} onToggle={() => setRevealed((r) => !r)} />
      </div>
    </>
  )
}

function Card({ title, description, children, footer }: { title: string; description: string; children: ReactNode; footer?: ReactNode }) {
  return (
    <section className="rounded-xl border bg-card">
      <div className="p-5">
        <h2 className="font-medium">{title}</h2>
        <p className="mt-1 mb-4 text-[13px] text-muted-foreground">{description}</p>
        {children}
      </div>
      {footer && <div className="flex items-center justify-end gap-3 border-t bg-muted/30 px-5 py-3">{footer}</div>}
    </section>
  )
}

function ThemePreview({ mode, active }: { mode: ThemePreference; active: boolean }) {
  const pane = (dark: boolean) => (
    <div className={cn('flex h-full flex-col gap-1.5 p-2', dark ? 'bg-neutral-950' : 'bg-white')}>
      <div className={cn('h-1.5 w-8 rounded-full', dark ? 'bg-neutral-700' : 'bg-neutral-300')} />
      <div className={cn('h-1.5 w-12 rounded-full', dark ? 'bg-neutral-800' : 'bg-neutral-200')} />
      <div className={cn('mt-auto h-4 rounded', dark ? 'bg-neutral-800' : 'bg-neutral-100')} />
    </div>
  )
  return (
    <div className={cn('relative h-20 overflow-hidden rounded-lg border transition-shadow', active ? 'ring-2 ring-foreground ring-offset-2 ring-offset-background' : 'hover:border-foreground/30')}>
      {mode === 'system' ? (
        <div className="grid h-full grid-cols-2">{pane(false)}{pane(true)}</div>
      ) : (
        pane(mode === 'dark')
      )}
    </div>
  )
}

function PasswordCard() {
  const { t } = useTranslation(['settings', 'users', 'common'])
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [touched, setTouched] = useState(false)
  const [currentError, setCurrentError] = useState<string | undefined>()

  const tooShort = next.length < MIN_PASSWORD
  const mismatch = next !== confirm
  const change = useMutation({
    mutationFn: () => meChangePassword({ currentPassword: current, newPassword: next }),
    onSuccess: () => {
      toast.success(t('settings:password.changed'))
      setCurrent('')
      setNext('')
      setConfirm('')
      setTouched(false)
    },
    onError: (e) => {
      if (e instanceof ApiError && e.status === 400) setCurrentError(errorMessage(e, t('common:state.error')))
      else toast.error(errorMessage(e, t('common:state.error')))
    },
  })

  const submit = () => {
    setTouched(true)
    setCurrentError(undefined)
    if (current && !tooShort && !mismatch) change.mutate()
  }

  return (
    <form onSubmit={(e) => { e.preventDefault(); submit() }} noValidate>
      <Card
        title={t('settings:password.title')}
        description={t('settings:password.description')}
        footer={
          <Button type="submit" size="sm" disabled={change.isPending}>
            {change.isPending && <Loader2 className="animate-spin" />}
            {t('settings:password.submit')}
          </Button>
        }
      >
        <div className="grid max-w-md gap-4">
          <FormField id="pw-current" label={t('settings:password.current')} error={currentError ?? (touched && !current ? t('common:form.required') : undefined)}>
            <PasswordInput id="pw-current" autoComplete="current-password" value={current} aria-invalid={!!currentError || (touched && !current)} onChange={(e) => setCurrent(e.target.value)} />
          </FormField>
          <FormField id="pw-new" label={t('settings:password.new')} error={touched && tooShort ? t('users:passwordTooShort', { count: MIN_PASSWORD }) : undefined} hint={t('users:passwordHint', { count: MIN_PASSWORD })}>
            <PasswordInput id="pw-new" autoComplete="new-password" value={next} aria-invalid={touched && tooShort} onChange={(e) => setNext(e.target.value)} />
          </FormField>
          <FormField id="pw-confirm" label={t('settings:password.confirm')} error={touched && mismatch ? t('settings:password.mismatch') : undefined}>
            <PasswordInput id="pw-confirm" autoComplete="new-password" value={confirm} aria-invalid={touched && mismatch} onChange={(e) => setConfirm(e.target.value)} />
          </FormField>
        </div>
      </Card>
    </form>
  )
}
