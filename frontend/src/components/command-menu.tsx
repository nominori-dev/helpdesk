import { useNavigate } from '@tanstack/react-router'
import { Languages, SunMoon } from 'lucide-react'
import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import {
  CommandDialog,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
  CommandSeparator,
} from '@/components/ui/command'
import { LANGUAGE_NAMES, LANGUAGES } from '@/i18n'
import { usePreferenceActions } from '@/lib/session'
import { useTheme } from '@/lib/theme'
import { NAV_ITEMS } from './nav'

/** ⌘K / Ctrl+K: jump to pages and change preferences (report search comes with the report detail milestone). */
export function CommandMenu({ open, onOpenChange, isAdmin }: { open: boolean; onOpenChange: (o: boolean) => void; isAdmin: boolean }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { resolved } = useTheme()
  const { setTheme, setLanguage } = usePreferenceActions()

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
    <CommandDialog open={open} onOpenChange={onOpenChange} title={t('userMenu.commandMenu')}>
      <CommandInput placeholder={t('command.placeholder')} />
      <CommandList>
        <CommandEmpty>{t('command.noResults')}</CommandEmpty>
        <CommandGroup heading={t('command.navigation')}>
          {NAV_ITEMS.filter((i) => isAdmin || !i.adminOnly).map((item) => (
            <CommandItem key={item.labelKey} onSelect={() => run(() => void navigate({ to: item.to }))}>
              <item.icon />
              {t(item.labelKey)}
            </CommandItem>
          ))}
        </CommandGroup>
        <CommandSeparator />
        <CommandGroup heading={t('command.preferences')}>
          <CommandItem onSelect={() => run(() => setTheme(resolved === 'dark' ? 'light' : 'dark'))}>
            <SunMoon />
            {t('command.toggleTheme')}
          </CommandItem>
          {LANGUAGES.map((l) => (
            <CommandItem key={l} value={`language ${LANGUAGE_NAMES[l]}`} onSelect={() => run(() => setLanguage(l))}>
              <Languages />
              {t('command.switchLanguage', { language: LANGUAGE_NAMES[l] })}
            </CommandItem>
          ))}
        </CommandGroup>
      </CommandList>
    </CommandDialog>
  )
}
