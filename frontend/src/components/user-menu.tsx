import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { Check, LogOut, Monitor, Moon, Sun } from 'lucide-react'
import { useTranslation } from 'react-i18next'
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
import { LANGUAGE_NAMES, LANGUAGES } from '@/i18n'
import type { CurrentUserDto } from '@/lib/api/generated/model'
import { logout, usePreferenceActions } from '@/lib/session'
import { type ThemePreference, useTheme } from '@/lib/theme'
import { lockAllVaults } from '@/features/vault/use-vault'

const THEMES: { value: ThemePreference; icon: typeof Sun }[] = [
  { value: 'system', icon: Monitor },
  { value: 'light', icon: Sun },
  { value: 'dark', icon: Moon },
]

export function UserMenu({ me }: { me: CurrentUserDto }) {
  const { t, i18n } = useTranslation()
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
          <div className="text-xs text-muted-foreground">{t('userMenu.signedInAs')}</div>
          <div className="truncate font-medium">{me.username}</div>
        </DropdownMenuLabel>
        <DropdownMenuSeparator />
        <div className="flex items-center justify-between px-2 py-1.5">
          <span className="text-sm">{t('userMenu.theme')}</span>
          <div className="flex rounded-full border p-0.5" role="radiogroup" aria-label={t('userMenu.theme')}>
            {THEMES.map(({ value, icon: Icon }) => (
              <button
                key={value}
                type="button"
                role="radio"
                aria-checked={preference === value}
                aria-label={t(`theme.${value}`)}
                onClick={() => setTheme(value)}
                className="grid size-6 place-items-center rounded-full text-muted-foreground transition-colors aria-checked:bg-accent aria-checked:text-foreground"
              >
                <Icon className="size-3.5" />
              </button>
            ))}
          </div>
        </div>
        <DropdownMenuSub>
          <DropdownMenuSubTrigger>{t('userMenu.language')}</DropdownMenuSubTrigger>
          <DropdownMenuSubContent>
            {LANGUAGES.map((l) => (
              <DropdownMenuItem key={l} onSelect={() => setLanguage(l)}>
                {LANGUAGE_NAMES[l]}
                {i18n.language === l && <Check className="ml-auto size-4" />}
              </DropdownMenuItem>
            ))}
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
          {t('actions.signOut')}
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <div className="px-2 py-1 text-xs text-muted-foreground tabular-nums">Helpdesk {__APP_VERSION__}</div>
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
