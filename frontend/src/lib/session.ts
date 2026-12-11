import { type QueryClient, queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useCallback } from 'react'
import i18n, { isLanguage, type Language, rememberLanguage } from '@/i18n'
import { getMeMeQueryKey, meMe, mePatchPreferences, meReplaceUiSettings } from '@/lib/api/generated/me/me'
import type { CurrentUserDto } from '@/lib/api/generated/model'
import { authLogin } from '@/lib/api/generated/auth/auth'
import { API_PREFIX, apiFetch } from '@/lib/api/http'
import { type Palette, type ThemePreference, useTheme } from '@/lib/theme'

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

const toPreference = (s: string): ThemePreference => (s === 'DARK' ? 'dark' : s === 'LIGHT' ? 'light' : 'system')
const toServerScheme = (p: ThemePreference) => p.toUpperCase() as 'SYSTEM' | 'LIGHT' | 'DARK'

/** Applies the server-side preferences (theme, accent, language) once the user is known. */
export function applyUserPreferences(me: CurrentUserDto, theme: ReturnType<typeof useTheme>) {
  theme.setPreference(toPreference(me.preferences.colorScheme))
  theme.setPalette(me.preferences.palette as Palette)
  const language = (me.uiSettings as Record<string, unknown>).language
  if (isLanguage(language) && language !== i18n.language) {
    rememberLanguage(language)
    void i18n.changeLanguage(language)
  }
}

/** Theme / accent / language changes: instant locally, persisted to the user's account when signed in. */
export function usePreferenceActions() {
  const theme = useTheme()
  const queryClient = useQueryClient()
  const me = useMe().data

  const savePreferences = useMutation({
    mutationFn: (body: Parameters<typeof mePatchPreferences>[0]) => mePatchPreferences(body),
    onSuccess: (preferences) =>
      queryClient.setQueryData(meQuery.queryKey, (old) => (old ? { ...old, preferences } : old)),
  })
  const saveUiSettings = useMutation({
    mutationFn: (body: Parameters<typeof meReplaceUiSettings>[0]) => meReplaceUiSettings(body),
    onSuccess: (uiSettings) =>
      queryClient.setQueryData(meQuery.queryKey, (old) => (old ? { ...old, uiSettings } : old)),
  })

  const setTheme = useCallback(
    (preference: ThemePreference) => {
      theme.setPreference(preference)
      if (me) savePreferences.mutate({ colorScheme: toServerScheme(preference) })
    },
    [theme, me, savePreferences],
  )

  const setLanguage = useCallback(
    (language: Language) => {
      rememberLanguage(language)
      void i18n.changeLanguage(language)
      if (me) saveUiSettings.mutate({ ...(me.uiSettings as Record<string, unknown>), language })
    },
    [me, saveUiSettings],
  )

  const setPalette = useCallback(
    (palette: Palette) => {
      theme.setPalette(palette)
      if (me) savePreferences.mutate({ palette })
    },
    [theme, me, savePreferences],
  )

  return { setTheme, setLanguage, setPalette }
}
