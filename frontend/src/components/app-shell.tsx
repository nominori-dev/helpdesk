import { Link, Outlet, useRouterState } from '@tanstack/react-router'
import { PanelsTopLeft, Search } from 'lucide-react'
import { motion, useAnimate, useReducedMotion } from 'motion/react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { CurrentUserDto } from '@/lib/api/generated/model'
import { useLayout } from '@/lib/layout'
import { pageEnter } from '@/lib/motion'
import { applyUserPreferences } from '@/lib/session'
import { useTheme } from '@/lib/theme'
import { cn } from '@/lib/utils'
import { CustomizePanel } from '@/features/layout/customize-panel'
import { NewIssueProvider } from '@/features/reports/new-issue'
import { SideNav, TopNav } from './app-nav'
import { CommandMenu } from './command-menu'
import { Logo } from './logo'
import { navPages } from './nav'
import { Button } from './ui/button'
import { UserMenu } from './user-menu'

/**
 * Vercel-style shell (docs/development/frontend-design.md §3): top bar, tab row with sliding underline, animated content.
 * The layout in use (ADR-0012) can move the navigation to the side on larger screens.
 */
export function AppShell({ me }: { me: CurrentUserDto }) {
  const { t, i18n } = useTranslation(['common', 'layout'])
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

  const { spec, customizing, openCustomize } = useLayout()
  const { nav, width } = spec.shell
  const pages = { ...navPages(spec.pages, isAdmin), section }
  const container = cn('mx-auto w-full', WIDTH[width])

  return (
    <NewIssueProvider>
      <div className={cn('flex min-h-dvh', customizing && 'max-lg:pb-[50dvh] lg:pr-80')}>
        {nav !== 'TOP' && (
          <aside className={cn('sticky top-0 hidden h-dvh shrink-0 flex-col border-r bg-background', nav === 'RAIL' ? 'w-14 md:flex' : 'w-56 lg:flex')}>
            <Link to="/" aria-label={t('common:appName')} className={cn('flex h-14 shrink-0 items-center gap-2 border-b font-semibold tracking-tight', nav === 'RAIL' ? 'justify-center' : 'px-4')}>
              <Logo />
              {nav === 'SIDE' && <span>{t('common:appName')}</span>}
            </Link>
            <SideNav {...pages} rail={nav === 'RAIL'} />
          </aside>
        )}
        <div className="min-w-0 flex-1">
          <header className="sticky top-0 z-40 border-b bg-background/80 backdrop-blur-md">
            <div className={cn(container, 'flex h-14 items-center gap-3 px-4 sm:px-6')}>
              <Link to="/" className={cn('flex items-center gap-2 font-semibold tracking-tight', TOP_ONLY[nav])}>
                <Logo />
                <span>{t('common:appName')}</span>
              </Link>
              <div className="ml-auto flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => setCommandOpen(true)}
                  aria-label={t('common:userMenu.commandMenu')}
                  className="flex h-8 items-center gap-2 rounded-md border bg-muted/40 px-2.5 text-[13px] whitespace-nowrap text-muted-foreground transition-colors hover:bg-muted md:w-64"
                >
                  <Search className="size-3.5" />
                  <span className="flex-1 truncate text-left max-md:hidden">{t('common:command.placeholder')}</span>
                  <kbd className="rounded border bg-background px-1.5 font-mono text-[10px]">⌘K</kbd>
                </button>
                <Button variant="ghost" size="icon-sm" aria-label={t('layout:customize')} title={t('layout:customize')} aria-pressed={!!customizing} onClick={() => openCustomize()}>
                  <PanelsTopLeft />
                </Button>
                <UserMenu me={me} />
              </div>
            </div>
            <TopNav {...pages} className={cn(container, TOP_ONLY[nav])} />
          </header>

          <main ref={scope} className={cn(container, 'px-4 py-6 sm:px-6 sm:py-8')}>
            <motion.div key={pathname} {...pageEnter}>
              <Outlet />
            </motion.div>
          </main>
        </div>

        <CommandMenu open={commandOpen} onOpenChange={setCommandOpen} isAdmin={isAdmin} />
        <CustomizePanel isAdmin={isAdmin} pathname={pathname} />
      </div>
    </NewIssueProvider>
  )
}

const WIDTH = { NORMAL: 'max-w-6xl', WIDE: 'max-w-[96rem]', FULL: 'max-w-none' } as const
/** What the side navigation replaces, from the width at which it appears; smaller screens always have the top one. */
const TOP_ONLY = { TOP: '', RAIL: 'md:hidden', SIDE: 'lg:hidden' } as const
