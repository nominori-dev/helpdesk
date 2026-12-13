import { zodResolver } from '@hookform/resolvers/zod'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { Loader2 } from 'lucide-react'
import { AnimatePresence, motion, useAnimate, useReducedMotion } from 'motion/react'
import { useEffect, useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { LanguageSelect } from '@/components/language-select'
import { Logo } from '@/components/logo'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { rememberLanguage } from '@/i18n'
import { ApiError } from '@/lib/api/http'
import { formatDuration } from '@/lib/format'
import { ease } from '@/lib/motion'
import { login } from '@/lib/session'
import { AsciiBugs } from './ascii-bugs'

const schema = z.object({ username: z.string().trim().min(1), password: z.string().min(1) })
type Values = z.infer<typeof schema>

export function LoginPage({ redirect }: { redirect?: string }) {
  const { t, i18n } = useTranslation('auth')
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const reduced = useReducedMotion()
  const [card, animateCard] = useAnimate()
  const [error, setError] = useState<string | null>(null)
  const [lockedUntil, setLockedUntil] = useState<number | null>(null)
  const [now, setNow] = useState(() => Date.now())
  const [done, setDone] = useState(false)
  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { username: '', password: '' } })

  const lockSeconds = lockedUntil ? Math.max(0, Math.ceil((lockedUntil - now) / 1000)) : 0
  useEffect(() => {
    if (!lockedUntil) return
    const id = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(id)
  }, [lockedUntil])
  useEffect(() => {
    if (lockedUntil && lockSeconds === 0) setLockedUntil(null)
  }, [lockedUntil, lockSeconds])

  const onSubmit = form.handleSubmit(async ({ username, password }) => {
    setError(null)
    try {
      await login(queryClient, username, password)
      setDone(true)
      // let the swarm scatter and the card dissolve before the shell takes over
      await new Promise((r) => setTimeout(r, reduced ? 0 : 420))
      // href keeps the query of the page the user came from (e.g. an agent's sign-in request); same-origin paths only
      if (redirect?.startsWith('/') && !redirect.startsWith('//')) await navigate({ href: redirect, replace: true })
      else await navigate({ to: '/reports', replace: true })
    } catch (e) {
      if (e instanceof ApiError && e.status === 429) {
        setLockedUntil(Date.now() + (e.retryAfterSeconds ?? 900) * 1000)
        setNow(Date.now())
      } else {
        setError(e instanceof ApiError && e.status === 401 ? t('invalid') : t('failed'))
      }
      form.setValue('password', '')
      form.setFocus('password')
      if (!reduced) void animateCard(card.current, { x: [0, -8, 7, -5, 3, 0] }, { duration: 0.4 })
    }
  })

  const message = lockSeconds > 0 ? t('locked', { time: formatDuration(lockSeconds, i18n.language) }) : error
  const busy = form.formState.isSubmitting || done

  return (
    <div className="relative grid min-h-dvh place-items-center overflow-hidden bg-background">
      <AsciiBugs className="absolute inset-0" scatter={done} />
      <div className="absolute top-4 right-4">
        <LanguageSelect
          onChange={(l) => {
            rememberLanguage(l)
            void i18n.changeLanguage(l)
          }}
        />
      </div>

      <motion.div
        ref={card}
        initial={{ opacity: 0, y: 12, scale: 0.98 }}
        animate={done ? { opacity: 0, scale: 0.97, filter: 'blur(4px)' } : { opacity: 1, y: 0, scale: 1 }}
        transition={{ duration: done ? 0.35 : 0.5, ease: ease.out }}
        className="relative w-full max-w-sm rounded-xl border bg-background/80 p-8 shadow-[0_8px_40px_-12px_rgb(0_0_0/0.18)] backdrop-blur-md"
      >
        <div className="mb-8 flex flex-col items-center gap-3 text-center">
          <Logo className="size-8" />
          <div>
            <h1 className="text-xl font-semibold tracking-tight">{t('title')}</h1>
            <p className="mt-1 text-muted-foreground">{t('subtitle')}</p>
          </div>
        </div>

        <form onSubmit={onSubmit} className="flex flex-col gap-4" noValidate>
          <div className="grid gap-1.5">
            <Label htmlFor="username">{t('username')}</Label>
            <Input id="username" autoComplete="username" autoFocus aria-invalid={!!form.formState.errors.username} {...form.register('username')} />
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="password">{t('password')}</Label>
            <Input id="password" type="password" autoComplete="current-password" aria-invalid={!!form.formState.errors.password} {...form.register('password')} />
          </div>

          <AnimatePresence initial={false}>
            {message && (
              <motion.p
                key="message"
                role="alert"
                initial={{ opacity: 0, height: 0 }}
                animate={{ opacity: 1, height: 'auto' }}
                exit={{ opacity: 0, height: 0 }}
                transition={{ duration: 0.2, ease: ease.out }}
                className="overflow-hidden text-[13px] text-destructive"
              >
                {message}
              </motion.p>
            )}
          </AnimatePresence>

          <Button type="submit" className="mt-2 w-full" disabled={busy || lockSeconds > 0}>
            <AnimatePresence mode="popLayout" initial={false}>
              <motion.span
                key={busy ? 'busy' : 'idle'}
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -6 }}
                transition={{ duration: 0.15 }}
                className="flex items-center gap-2"
              >
                {busy && <Loader2 className="size-4 animate-spin" />}
                {busy ? t('submitting') : t('submit')}
              </motion.span>
            </AnimatePresence>
          </Button>
        </form>
      </motion.div>
    </div>
  )
}
