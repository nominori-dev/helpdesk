import type { LinkProps } from '@tanstack/react-router'
import { Activity, FolderKanban, LayoutList, type LucideIcon, Plug, Settings, SquareKanban, SquareTerminal, Users } from 'lucide-react'
import { SSH_ENABLED } from '@/features/ssh/feature'

export interface NavItem {
  to: LinkProps['to']
  labelKey: 'nav.reports' | 'nav.board' | 'nav.projects' | 'nav.connections' | 'nav.telemetry' | 'nav.ssh' | 'nav.users' | 'nav.settings'
  icon: LucideIcon
  adminOnly?: boolean
}

/** Top-level pages (docs/development/frontend-design.md §5); admin pages are hidden for USER accounts. */
export const NAV_ITEMS: NavItem[] = [
  { to: '/reports', labelKey: 'nav.reports', icon: LayoutList },
  { to: '/board', labelKey: 'nav.board', icon: SquareKanban },
  { to: '/projects', labelKey: 'nav.projects', icon: FolderKanban, adminOnly: true },
  { to: '/connections', labelKey: 'nav.connections', icon: Plug, adminOnly: true },
  { to: '/telemetry', labelKey: 'nav.telemetry', icon: Activity },
  // Web SSH is deprecated and hidden unless built with VITE_SSH_ENABLED=true (ADR-0009).
  ...(SSH_ENABLED ? [{ to: '/ssh', labelKey: 'nav.ssh', icon: SquareTerminal, adminOnly: true } satisfies NavItem] : []),
  { to: '/users', labelKey: 'nav.users', icon: Users, adminOnly: true },
  { to: '/settings', labelKey: 'nav.settings', icon: Settings },
]
