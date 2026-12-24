import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { Check, LogOut, Monitor, Moon, PanelsTopLeft, Sun } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Avatar, AvatarFallback } from '@/components/ui/avatar'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuSub,
  DropdownMenuSubContent,
  DropdownMenuSubTrigger,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { layoutText } from '@/features/layout/labels'
import { CUSTOMIZE_NS } from '@/features/layout/namespaces'
import { LANGUAGE_NAMES, LANGUAGES } from '@/i18n'
import { errorMessage } from '@/lib/api/errors'
import type { CurrentUserDto } from '@/lib/api/generated/model'
import { useLayout } from '@/lib/layout'
import { logout, usePreferenceActions } from '@/lib/session'
import { type ThemePreference, useTheme } from '@/lib/theme'
import { lockAllVaults } from '@/features/vault/use-vault'

const THEMES: { value: ThemePreference; icon: typeof Sun }[] = [
  { value: 'system', icon: Monitor },
  { value: 'light', icon: Sun },
  { value: 'dark', icon: Moon },
]

export function UserMenu({ me }: { me: CurrentUserDto }) {
  const { t, i18n } = useTranslation(CUSTOMIZE_NS)
  const { layouts, active, select, openCustomize } = useLayout()
  const { preference } = useTheme()
  const { setTheme, setLanguage } = usePreferenceActions()
  const queryClient = useQueryClient()
  const navigate = useNavigate()

  return (
    <DropdownMenu>
      <DropdownMenuTrigger className="rounded-full outline-none focus-visible:ring-2 focus-visible:ring-ring">
        <Avatar className="size-7">
          <AvatarFallback className="bg-gradient-to-br from-brand/80 to-brand/30 text-[11px] font-medium text-white uppercase">
            {me.username.slice(0, 2)}
          </AvatarFallback>
        </Avatar>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-56">
        <DropdownMenuLabel className="font-normal">
          <div className="text-xs text-muted-foreground">{t('common:userMenu.signedInAs')}</div>
          <div className="truncate font-medium">{me.username}</div>
        </DropdownMenuLabel>
        <DropdownMenuSeparator />
        <div className="flex items-center justify-between px-2 py-1.5">
          <span className="text-sm">{t('common:userMenu.theme')}</span>
          <div className="flex rounded-full border p-0.5" role="radiogroup" aria-label={t('common:userMenu.theme')}>
            {THEMES.map(({ value, icon: Icon }) => (
              <button
                key={value}
                type="button"
                role="radio"
                aria-checked={preference === value}
                aria-label={t(`common:theme.${value}`)}
                onClick={() => setTheme(value)}
                className="grid size-6 place-items-center rounded-full text-muted-foreground transition-colors aria-checked:bg-accent aria-checked:text-foreground"
              >
                <Icon className="size-3.5" />
              </button>
            ))}
          </div>
        </div>
        <DropdownMenuSub>
          <DropdownMenuSubTrigger>{t('common:userMenu.language')}</DropdownMenuSubTrigger>
          <DropdownMenuSubContent>
            {LANGUAGES.map((l) => (
              <DropdownMenuItem key={l} onSelect={() => setLanguage(l)}>
                {LANGUAGE_NAMES[l]}
                {i18n.language === l && <Check className="ml-auto size-4" />}
              </DropdownMenuItem>
            ))}
          </DropdownMenuSubContent>
        </DropdownMenuSub>
        <DropdownMenuSub>
          <DropdownMenuSubTrigger>{t('layout:title')}</DropdownMenuSubTrigger>
          <DropdownMenuSubContent className="max-w-64">
            {layouts.map((l) => (
              <DropdownMenuItem key={l.id} onSelect={() => select(l.id).catch((e) => toast.error(errorMessage(e, t('common:state.error'))))}>
                <span className="truncate">{layoutText(t, l).name}</span>
                {l.id === active.id && <Check className="ml-auto size-4" />}
              </DropdownMenuItem>
            ))}
            <DropdownMenuSeparator />
            <DropdownMenuItem onSelect={() => openCustomize()}>
              <PanelsTopLeft className="size-4" />
              {t('layout:customize')}
            </DropdownMenuItem>
          </DropdownMenuSubContent>
        </DropdownMenuSub>
        <DropdownMenuSeparator />
        <DropdownMenuItem
          onSelect={async () => {
            lockAllVaults()
            await logout(queryClient)
            await navigate({ to: '/login' })
          }}
        >
          <LogOut className="size-4" />
          {t('common:actions.signOut')}
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <div className="px-2 py-1 text-xs text-muted-foreground tabular-nums">Helpdesk {__APP_VERSION__}</div>
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
