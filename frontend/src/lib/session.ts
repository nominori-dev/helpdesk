import { type QueryClient, queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useCallback } from 'react'
import i18n, { isLanguage, type Language, rememberLanguage } from '@/i18n'
import { getMeMeQueryKey, meMe, meReplaceUiSettings } from '@/lib/api/generated/me/me'
import type { CurrentUserDto } from '@/lib/api/generated/model'
import { authLogin } from '@/lib/api/generated/auth/auth'
import { API_PREFIX, apiFetch } from '@/lib/api/http'
import { type Palette, PALETTES, type ThemePreference, useTheme } from '@/lib/theme'

/** The signed-in user; a 401 means "not signed in". Cached for the whole session. */
export const meQuery = queryOptions({
  queryKey: getMeMeQueryKey(),
  queryFn: () => meMe(),
  staleTime: 5 * 60_000,
  retry: false,
})

export function useMe() {
  return useQuery(meQuery)
}

export async function login(queryClient: QueryClient, username: string, password: string) {
  await authLogin({ username, password })
  await queryClient.fetchQuery({ ...meQuery, staleTime: 0 })
}

export async function logout(queryClient: QueryClient) {
  try {
    await apiFetch(`${API_PREFIX}/auth/logout`, { method: 'POST' })
  } finally {
    queryClient.clear()
  }
}

type UiSettings = Record<string, unknown>

const THEMES: readonly ThemePreference[] = ['system', 'light', 'dark']

/**
 * Theme, accent and language live in the user's `uiSettings` (ADR-0004) as `theme`, `palette` and `language`.
 * Missing or unknown values fall back to the defaults, so an empty object means "system theme, default accent".
 */
export function readUiPreferences(settings: UiSettings) {
  const theme = THEMES.includes(settings.theme as ThemePreference) ? (settings.theme as ThemePreference) : 'system'
  const palette = (settings.palette as string) in PALETTES ? (settings.palette as Palette) : 'DEFAULT'
  const language = isLanguage(settings.language) ? settings.language : undefined
  return { theme, palette, language }
}

/** Applies the account's theme, accent and language once the user is known. */
export function applyUserPreferences(me: CurrentUserDto, theme: ReturnType<typeof useTheme>) {
  const prefs = readUiPreferences(me.uiSettings as UiSettings)
  theme.setPreference(prefs.theme)
  theme.setPalette(prefs.palette)
  if (prefs.language && prefs.language !== i18n.language) {
    rememberLanguage(prefs.language)
    void i18n.changeLanguage(prefs.language)
  }
}

/** Theme / accent / language changes: instant locally, persisted to the user's account when signed in. */
export function usePreferenceActions() {
  const theme = useTheme()
  const queryClient = useQueryClient()
  const me = useMe().data

  const saveUiSettings = useMutation({
    mutationFn: (body: UiSettings) => meReplaceUiSettings(body),
    onSuccess: (uiSettings) =>
      queryClient.setQueryData(meQuery.queryKey, (old) => (old ? { ...old, uiSettings } : old)),
  })

  /** Merges into the latest cached settings, so quick successive changes never overwrite each other. */
  const save = useCallback(
    (patch: UiSettings) => {
      const current = queryClient.getQueryData(meQuery.queryKey)
      if (!current) return
      const next = { ...(current.uiSettings as UiSettings), ...patch }
      queryClient.setQueryData(meQuery.queryKey, { ...current, uiSettings: next })
      saveUiSettings.mutate(next)
    },
    [queryClient, saveUiSettings],
  )

  const setTheme = useCallback(
    (preference: ThemePreference) => {
      theme.setPreference(preference)
      if (me) save({ theme: preference })
    },
    [theme, me, save],
  )

  const setLanguage = useCallback(
    (language: Language) => {
      rememberLanguage(language)
      void i18n.changeLanguage(language)
      if (me) save({ language })
    },
    [me, save],
  )

  const setPalette = useCallback(
    (palette: Palette) => {
      theme.setPalette(palette)
      if (me) save({ palette })
    },
    [theme, me, save],
  )

  return { setTheme, setLanguage, setPalette }
}
