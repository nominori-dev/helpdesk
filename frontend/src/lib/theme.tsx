import { createContext, type ReactNode, useCallback, useContext, useEffect, useMemo, useState } from 'react'

export type ThemePreference = 'system' | 'light' | 'dark'
export type Palette = 'DEFAULT' | 'OCEAN' | 'FOREST' | 'SUNSET' | 'ROSE' | 'PURPLE' | 'SLATE'

/** Accent colours; the chosen key is saved as `palette` in the user's uiSettings. */
export const PALETTES: Record<Palette, string> = {
  DEFAULT: '#1a6dff',
  OCEAN: '#00838f',
  FOREST: '#2e7d32',
  SUNSET: '#e65100',
  ROSE: '#c2185b',
  PURPLE: '#6a1b9a',
  SLATE: '#455a64',
}

const THEME_KEY = 'helpdesk.theme'
const PALETTE_KEY = 'helpdesk.palette'

interface ThemeState {
  preference: ThemePreference
  resolved: 'light' | 'dark'
  palette: Palette
  setPreference: (p: ThemePreference) => void
  setPalette: (p: Palette) => void
}

const ThemeContext = createContext<ThemeState | null>(null)

const media = () => window.matchMedia('(prefers-color-scheme: dark)')

function stored<T extends string>(key: string, allowed: readonly T[], fallback: T): T {
  const value = localStorage.getItem(key)
  return allowed.includes(value as T) ? (value as T) : fallback
}

/** Theme and accent are applied instantly from localStorage (see index.html) and synced with the account's uiSettings. */
export function ThemeProvider({ children }: { children: ReactNode }) {
  const [preference, setPreferenceState] = useState<ThemePreference>(() =>
    stored(THEME_KEY, ['system', 'light', 'dark'], 'system'),
  )
  const [palette, setPaletteState] = useState<Palette>(() =>
    stored(PALETTE_KEY, Object.keys(PALETTES) as Palette[], 'DEFAULT'),
  )
  const [systemDark, setSystemDark] = useState(() => media().matches)

  useEffect(() => {
    const m = media()
    const onChange = () => setSystemDark(m.matches)
    m.addEventListener('change', onChange)
    return () => m.removeEventListener('change', onChange)
  }, [])

  const resolved = preference === 'system' ? (systemDark ? 'dark' : 'light') : preference

  useEffect(() => {
    const root = document.documentElement
    // Short global colour transition so switching themes cross-fades instead of flashing.
    root.classList.add('theme-transition')
    root.classList.toggle('dark', resolved === 'dark')
    const timer = window.setTimeout(() => root.classList.remove('theme-transition'), 250)
    return () => window.clearTimeout(timer)
  }, [resolved])

  useEffect(() => {
    document.documentElement.style.setProperty('--brand', PALETTES[palette])
  }, [palette])

  const setPreference = useCallback((p: ThemePreference) => {
    localStorage.setItem(THEME_KEY, p)
    setPreferenceState(p)
  }, [])
  const setPalette = useCallback((p: Palette) => {
    localStorage.setItem(PALETTE_KEY, p)
    setPaletteState(p)
  }, [])

  const value = useMemo(
    () => ({ preference, resolved, palette, setPreference, setPalette }),
    [preference, resolved, palette, setPreference, setPalette],
  )
  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>
}

export function useTheme(): ThemeState {
  const ctx = useContext(ThemeContext)
  if (!ctx) throw new Error('useTheme must be used inside ThemeProvider')
  return ctx
}
