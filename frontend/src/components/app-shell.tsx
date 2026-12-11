import { Link, Outlet, useRouterState } from '@tanstack/react-router'
import { Search } from 'lucide-react'
import { LayoutGroup, motion, useAnimate, useReducedMotion } from 'motion/react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { CurrentUserDto } from '@/lib/api/generated/model'
import { pageEnter, spring } from '@/lib/motion'
import { applyUserPreferences } from '@/lib/session'
import { useTheme } from '@/lib/theme'
import { cn } from '@/lib/utils'
import { NewIssueProvider } from '@/features/reports/new-issue'
import { CommandMenu } from './command-menu'
import { Logo } from './logo'
import { NAV_ITEMS } from './nav'
import { UserMenu } from './user-menu'

/** Vercel-style shell (docs/development/frontend-design.md §3): top bar, tab row with sliding underline, animated content. */
export function AppShell({ me }: { me: CurrentUserDto }) {
  const { t, i18n } = useTranslation()
  const theme = useTheme()
  const [commandOpen, setCommandOpen] = useState(false)
  const pathname = useRouterState({ select: (s) => s.location.pathname })
  const isAdmin = me.role === 'ADMIN'
  const section = '/' + (pathname.split('/')[1] ?? '')
  const reduced = useReducedMotion()
  const [scope, animate] = useAnimate()

  // Adopt the account's theme, accent and language once per session.
  const applied = useRef(false)
  useEffect(() => {
    if (applied.current) return
    applied.current = true
    applyUserPreferences(me, theme)
  }, [me, theme])

  // Language switch: brief cross-fade of the content instead of a hard text swap.
  useEffect(() => {
    const onChange = () => {
      if (!reduced && scope.current) void animate(scope.current, { opacity: [0.35, 1] }, { duration: 0.3 })
    }
    i18n.on('languageChanged', onChange)
    return () => i18n.off('languageChanged', onChange)
  }, [i18n, animate, scope, reduced])

  return (
    <NewIssueProvider>
    <div className="min-h-dvh">
      <header className="sticky top-0 z-40 border-b bg-background/80 backdrop-blur-md">
        <div className="mx-auto flex h-14 max-w-6xl items-center gap-3 px-6">
          <Link to="/reports" className="flex items-center gap-2 font-semibold tracking-tight">
            <Logo />
            <span>{t('appName')}</span>
          </Link>
          <div className="ml-auto flex items-center gap-2">
            <button
              type="button"
              onClick={() => setCommandOpen(true)}
              aria-label={t('userMenu.commandMenu')}
              className="flex h-8 items-center gap-2 rounded-md border bg-muted/40 px-2.5 text-[13px] whitespace-nowrap text-muted-foreground transition-colors hover:bg-muted md:w-64"
            >
              <Search className="size-3.5" />
              <span className="flex-1 truncate text-left max-md:hidden">{t('command.placeholder')}</span>
              <kbd className="rounded border bg-background px-1.5 font-mono text-[10px]">⌘K</kbd>
            </button>
            <UserMenu me={me} />
          </div>
        </div>
        <nav className="mx-auto flex max-w-6xl gap-1 px-4">
          <LayoutGroup id="main-nav">
            {NAV_ITEMS.filter((i) => isAdmin || !i.adminOnly).map((item) => {
              const active = section === item.to
              return (
                <Link
                  key={item.labelKey}
                  to={item.to}
                  className={cn(
                    'relative px-3 py-2.5 text-[13px] transition-colors',
                    active ? 'text-foreground' : 'text-muted-foreground hover:text-foreground',
                  )}
                >
                  <span className="relative z-10">{t(item.labelKey)}</span>
                  {active && (
                    <motion.span layoutId="nav-underline" transition={spring.layout} className="absolute inset-x-2 -bottom-px h-0.5 rounded-full bg-foreground" />
                  )}
                </Link>
              )
            })}
          </LayoutGroup>
        </nav>
      </header>

      <main ref={scope} className="mx-auto max-w-6xl px-6 py-8">
        <motion.div key={pathname} {...pageEnter}>
          <Outlet />
        </motion.div>
      </main>

      <CommandMenu open={commandOpen} onOpenChange={setCommandOpen} isAdmin={isAdmin} />
    </div>
    </NewIssueProvider>
  )
}
