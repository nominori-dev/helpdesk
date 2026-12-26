import { keepPreviousData } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { FolderKanban, Languages, Loader2, PanelsTopLeft, Plus, SunMoon } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import {
  CommandDialog,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
  CommandSeparator,
} from '@/components/ui/command'
import { SeverityBadge } from '@/components/status'
import { layoutText } from '@/features/layout/labels'
import { CUSTOMIZE_NS } from '@/features/layout/namespaces'
import { PLUGIN_ICON } from '@/features/plugins/icons'
import { usePluginUi } from '@/features/plugins/use-plugin-ui'
import { useNewIssue } from '@/features/reports/new-issue'
import { LANGUAGE_NAMES, LANGUAGES } from '@/i18n'
import { errorMessage } from '@/lib/api/errors'
import { useProjectList } from '@/lib/api/generated/project/project'
import { useReportList } from '@/lib/api/generated/report/report'
import { useLayout } from '@/lib/layout'
import { usePreferenceActions } from '@/lib/session'
import { useTheme } from '@/lib/theme'
import { NAV_ITEMS } from './nav'

/** ⌘K / Ctrl+K: search reports (title, description or #id) and projects, jump to pages, create an issue, change preferences. */
export function CommandMenu({ open, onOpenChange, isAdmin }: { open: boolean; onOpenChange: (o: boolean) => void; isAdmin: boolean }) {
  const { t } = useTranslation(CUSTOMIZE_NS)
  const { layouts, select, openCustomize } = useLayout()
  const navigate = useNavigate()
  const { resolved } = useTheme()
  const { setTheme, setLanguage } = usePreferenceActions()
  const openNewIssue = useNewIssue()
  const [query, setQuery] = useState('')
  const [debounced, setDebounced] = useState('')

  useEffect(() => {
    const id = window.setTimeout(() => setDebounced(query.trim().replace(/^#/, '')), 180)
    return () => window.clearTimeout(id)
  }, [query])
  useEffect(() => {
    if (!open) setQuery('')
  }, [open])

  const searching = debounced.length >= 1
  const reports = useReportList(
    { q: debounced, size: 6 },
    { query: { enabled: open && searching, placeholderData: keepPreviousData, staleTime: 10_000 } },
  )
  const projects = useProjectList({ query: { enabled: open && isAdmin } })
  const pluginPages = usePluginUi('page')
  const needle = query.trim().toLowerCase()
  const matchingProjects = needle ? (projects.data ?? []).filter((p) => p.name.toLowerCase().includes(needle)).slice(0, 5) : []

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key.toLowerCase() === 'k' && (e.metaKey || e.ctrlKey)) {
        e.preventDefault()
        onOpenChange(!open)
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open, onOpenChange])

  const run = (fn: () => void) => {
    onOpenChange(false)
    fn()
  }

  return (
    <CommandDialog open={open} onOpenChange={onOpenChange} title={t('common:userMenu.commandMenu')}>
      <CommandInput placeholder={t('common:command.placeholder')} value={query} onValueChange={setQuery} />
      <CommandList>
        <CommandEmpty>{reports.isFetching ? t('common:command.searching') : t('common:command.noResults')}</CommandEmpty>
        {searching && (reports.data?.items.length ?? 0) > 0 && (
          <CommandGroup heading={t('common:command.reports')}>
            {reports.data?.items.map((r) => (
              // value includes the query so cmdk's own filter never hides server-side matches
              <CommandItem key={r.id} value={`report ${r.id} ${r.title} ${query}`} onSelect={() => run(() => void navigate({ to: '/reports/$id', params: { id: String(r.id) } }))}>
                <span className="w-10 shrink-0 font-mono text-xs text-muted-foreground">#{r.id}</span>
                <span className="flex-1 truncate">{r.title}</span>
                <SeverityBadge severity={r.severity} />
              </CommandItem>
            ))}
            {reports.isFetching && <Loader2 className="mx-auto my-1 size-3.5 animate-spin text-muted-foreground" />}
          </CommandGroup>
        )}
        {matchingProjects.length > 0 && (
          <CommandGroup heading={t('common:command.projects')}>
            {matchingProjects.map((p) => (
              <CommandItem key={p.id} value={`project ${p.name} ${query}`} onSelect={() => run(() => void navigate({ to: '/projects/$id', params: { id: String(p.id) } }))}>
                <FolderKanban />
                {p.name}
              </CommandItem>
            ))}
          </CommandGroup>
        )}
        <CommandGroup heading={t('common:command.actions')}>
          <CommandItem value="new issue create" onSelect={() => run(() => openNewIssue())}>
            <Plus />
            {t('common:command.newIssue')}
          </CommandItem>
        </CommandGroup>
        <CommandGroup heading={t('common:command.navigation')}>
          {NAV_ITEMS.filter((i) => isAdmin || !i.adminOnly).map((item) => (
            <CommandItem key={item.labelKey} onSelect={() => run(() => void navigate({ to: item.to }))}>
              <item.icon />
              {t(`common:${item.labelKey}`)}
            </CommandItem>
          ))}
          {pluginPages.map((ui) => {
            const Icon = PLUGIN_ICON[ui.icon]
            return (
              <CommandItem key={`${ui.plugin}/${ui.key}`} value={`plugin ${ui.plugin}/${ui.key}`} keywords={[ui.title, ui.pluginName]} onSelect={() => run(() => void navigate({ to: '/plugin/$plugin/$page', params: { plugin: ui.plugin, page: ui.key } }))}>
                <Icon />
                {ui.title}
              </CommandItem>
            )
          })}
        </CommandGroup>
        <CommandSeparator />
        <CommandGroup heading={t('common:command.preferences')}>
          <CommandItem onSelect={() => run(() => setTheme(resolved === 'dark' ? 'light' : 'dark'))}>
            <SunMoon />
            {t('common:command.toggleTheme')}
          </CommandItem>
          <CommandItem value="customize layout" keywords={[t('layout:customize')]} onSelect={() => run(() => openCustomize())}>
            <PanelsTopLeft />
            {t('layout:customize')}
          </CommandItem>
          {layouts.map((l) => {
            const name = layoutText(t, l).name
            return (
              <CommandItem key={l.id} value={`layout ${l.id}`} keywords={[name, t('layout:title')]} onSelect={() => run(() => select(l.id).catch((e) => toast.error(errorMessage(e, t('common:state.error')))))}>
                <PanelsTopLeft />
                {t('layout:title')}: {name}
              </CommandItem>
            )
          })}
          {LANGUAGES.map((l) => (
            <CommandItem key={l} value={`language ${LANGUAGE_NAMES[l]}`} onSelect={() => run(() => setLanguage(l))}>
              <Languages />
              {t('common:command.switchLanguage', { language: LANGUAGE_NAMES[l] })}
            </CommandItem>
          ))}
        </CommandGroup>
      </CommandList>
    </CommandDialog>
  )
}
