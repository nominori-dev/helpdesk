import { Link } from '@tanstack/react-router'
import { Ellipsis, Eye } from 'lucide-react'
import { LayoutGroup, motion } from 'motion/react'
import { useTranslation } from 'react-i18next'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel, DropdownMenuSeparator, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'
import { useLayout } from '@/lib/layout'
import { spring } from '@/lib/motion'
import { cn } from '@/lib/utils'
import { PLUGIN_ICON } from '@/features/plugins/icons'
import { usePluginUi } from '@/features/plugins/use-plugin-ui'
import type { NavItem } from './nav'

interface NavProps { visible: NavItem[]; hidden: NavItem[]; section: string }

/** Tab row with a sliding underline. Scrolls sideways when the tabs do not fit. */
export function TopNav({ visible, hidden, section, className }: NavProps & { className?: string }) {
  const { t } = useTranslation(['common', 'layout'])
  const icons = useLayout().spec.shell.navLabels === 'ICON_TEXT'
  const underline = <motion.span layoutId="nav-underline" transition={spring.layout} className="absolute inset-x-2 -bottom-px h-0.5 rounded-full bg-foreground" />
  return (
    <nav aria-label={t('common:command.navigation')} className={cn('mx-auto -mb-px flex gap-1 overflow-x-auto px-1 pb-px [scrollbar-width:none] sm:px-4', className)}>
      <LayoutGroup id="main-nav">
        {visible.map((item) => {
          const active = section === item.to
          return (
            <Link
              key={item.page}
              to={item.to}
              className={cn('relative flex shrink-0 items-center gap-2 px-3 py-2.5 text-[13px] transition-colors', active ? 'text-foreground' : 'text-muted-foreground hover:text-foreground')}
            >
              {icons && <item.icon className="size-3.5" />}
              <span className="relative z-10">{t(`common:${item.labelKey}`)}</span>
              {active && underline}
            </Link>
          )
        })}
        <MoreMenu hidden={hidden} align="end" className={cn('relative flex shrink-0 items-center gap-1.5 px-3 py-2.5 text-[13px]', moreColor(hidden, section))}>
          <Ellipsis className="size-3.5" />
          {t('layout:more')}
          {hidden.some((i) => i.to === section) && underline}
        </MoreMenu>
      </LayoutGroup>
    </nav>
  )
}

/** Navigation at the side: with labels, or as a rail of icons with tooltips. */
export function SideNav({ visible, hidden, section, rail }: NavProps & { rail: boolean }) {
  const { t } = useTranslation(['common', 'layout'])
  const icons = useLayout().spec.shell.navLabels === 'ICON_TEXT'
  const itemClass = (active: boolean) =>
    cn('relative flex h-9 w-full items-center gap-2.5 rounded-md text-[13px] transition-colors', rail ? 'justify-center' : 'px-2.5', active ? 'text-foreground' : 'text-muted-foreground hover:bg-accent/60 hover:text-foreground')
  return (
    <nav aria-label={t('common:command.navigation')} className="flex min-h-0 flex-1 flex-col gap-0.5 overflow-y-auto p-2">
      <LayoutGroup id="side-nav">
        {visible.map((item) => {
          const active = section === item.to
          const link = (
            <Link key={item.page} to={item.to} aria-label={rail ? t(`common:${item.labelKey}`) : undefined} className={itemClass(active)}>
              {active && <motion.span layoutId="side-nav-active" transition={spring.layout} className="absolute inset-0 rounded-md bg-accent" />}
              {(rail || icons) && <item.icon className="relative size-4 shrink-0" />}
              {!rail && <span className="relative truncate">{t(`common:${item.labelKey}`)}</span>}
            </Link>
          )
          return rail ? <Hint key={item.page} label={t(`common:${item.labelKey}`)}>{link}</Hint> : link
        })}
        <MoreMenu hidden={hidden} align="start" label={t('layout:more')} className={cn(itemClass(false), moreColor(hidden, section))}>
          <Ellipsis className="size-4 shrink-0" />
          {!rail && t('layout:more')}
        </MoreMenu>
      </LayoutGroup>
    </nav>
  )
}

function Hint({ label, children }: { label: string; children: React.ReactElement }) {
  return (
    <Tooltip>
      <TooltipTrigger asChild>{children}</TooltipTrigger>
      <TooltipContent side="right">{label}</TooltipContent>
    </Tooltip>
  )
}

const moreColor = (hidden: NavItem[], section: string) =>
  hidden.some((i) => i.to === section) ? 'text-foreground' : 'text-muted-foreground transition-colors hover:text-foreground'

/** Pages of plugins, and pages the layout hides: always one click away, with a shortcut to show them again. */
function MoreMenu({ hidden, align, className, label, children }: { hidden: NavItem[]; align: 'start' | 'end'; className: string; label?: string; children: React.ReactNode }) {
  const { t } = useTranslation(['common', 'layout'])
  const { openCustomize } = useLayout()
  const plugins = usePluginUi('page')
  if (!hidden.length && !plugins.length) return null
  return (
    <DropdownMenu>
      <DropdownMenuTrigger aria-label={label} className={cn(className, 'rounded-md outline-none focus-visible:ring-2 focus-visible:ring-ring')}>{children}</DropdownMenuTrigger>
      <DropdownMenuContent align={align} className="min-w-48">
        {plugins.length > 0 && <DropdownMenuLabel className="text-xs font-normal text-muted-foreground">{t('common:nav.plugins')}</DropdownMenuLabel>}
        {plugins.map((ui) => {
          const Icon = PLUGIN_ICON[ui.icon]
          return (
            <DropdownMenuItem key={`${ui.plugin}/${ui.key}`} asChild>
              <Link to="/plugin/$plugin/$page" params={{ plugin: ui.plugin, page: ui.key }}><Icon />{ui.title}</Link>
            </DropdownMenuItem>
          )
        })}
        {plugins.length > 0 && hidden.length > 0 && <DropdownMenuSeparator />}
        {hidden.length > 0 && <DropdownMenuLabel className="text-xs font-normal text-muted-foreground">{t('layout:hiddenPages')}</DropdownMenuLabel>}
        {hidden.map((item) => (
          <DropdownMenuItem key={item.page} asChild>
            <Link to={item.to}><item.icon />{t(`common:${item.labelKey}`)}</Link>
          </DropdownMenuItem>
        ))}
        <DropdownMenuSeparator />
        <DropdownMenuItem onSelect={() => openCustomize('nav')}><Eye />{t('layout:chooseVisible')}</DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
