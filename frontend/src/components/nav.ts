import type { LinkProps } from '@tanstack/react-router'
import { Activity, FolderKanban, LayoutList, type LucideIcon, Plug, Puzzle, Settings, SquareKanban, SquareTerminal, Users } from 'lucide-react'
import { SSH_ENABLED } from '@/features/ssh/feature'
import type { LayoutSpec, PagesSpecOrderItem } from '@/lib/api/generated/model'

export type PageId = PagesSpecOrderItem

export interface NavItem {
  page: PageId
  to: NonNullable<LinkProps['to']>
  labelKey: 'nav.reports' | 'nav.board' | 'nav.projects' | 'nav.connections' | 'nav.plugins' | 'nav.telemetry' | 'nav.ssh' | 'nav.users' | 'nav.settings'
  icon: LucideIcon
  adminOnly?: boolean
}

/** Top-level pages (docs/development/frontend-design.md §5); admin pages are hidden for USER accounts. */
export const NAV_ITEMS: NavItem[] = [
  { page: 'REPORTS', to: '/reports', labelKey: 'nav.reports', icon: LayoutList },
  { page: 'BOARD', to: '/board', labelKey: 'nav.board', icon: SquareKanban },
  { page: 'PROJECTS', to: '/projects', labelKey: 'nav.projects', icon: FolderKanban, adminOnly: true },
  { page: 'CONNECTIONS', to: '/connections', labelKey: 'nav.connections', icon: Plug, adminOnly: true },
  { page: 'PLUGINS', to: '/plugins', labelKey: 'nav.plugins', icon: Puzzle, adminOnly: true },
  { page: 'TELEMETRY', to: '/telemetry', labelKey: 'nav.telemetry', icon: Activity },
  // Web SSH is deprecated and hidden unless built with VITE_SSH_ENABLED=true (ADR-0009).
  ...(SSH_ENABLED ? [{ page: 'SSH', to: '/ssh', labelKey: 'nav.ssh', icon: SquareTerminal, adminOnly: true } satisfies NavItem] : []),
  { page: 'USERS', to: '/users', labelKey: 'nav.users', icon: Users, adminOnly: true },
  { page: 'SETTINGS', to: '/settings', labelKey: 'nav.settings', icon: Settings },
]

/**
 * The pages this user can open, in the layout's order. The role decides which pages there are; a layout only sorts them
 * and moves some into the "More" menu, so it can neither remove a page nor give access to one.
 */
export function navPages(pages: LayoutSpec['pages'], isAdmin: boolean): { visible: NavItem[]; hidden: NavItem[] } {
  const allowed = NAV_ITEMS.filter((i) => isAdmin || !i.adminOnly)
  const rank = (i: NavItem) => {
    const at = pages.order.indexOf(i.page)
    return at < 0 ? pages.order.length : at
  }
  const sorted = [...allowed].sort((a, b) => rank(a) - rank(b))
  return { visible: sorted.filter((i) => !pages.hidden.includes(i.page)), hidden: sorted.filter((i) => pages.hidden.includes(i.page)) }
}

/** Where the layout starts; the reports list when this user cannot open the chosen page. */
export function startPath(spec: LayoutSpec, isAdmin: boolean): NavItem['to'] {
  return NAV_ITEMS.find((i) => i.page === spec.shell.startPage && (isAdmin || !i.adminOnly))?.to ?? '/reports'
}
