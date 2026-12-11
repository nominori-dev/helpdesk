import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import enAuth from './locales/en/auth.json'
import enCommon from './locales/en/common.json'
import enReports from './locales/en/reports.json'
import plAuth from './locales/pl/auth.json'
import plCommon from './locales/pl/common.json'
import plReports from './locales/pl/reports.json'
import ruAuth from './locales/ru/auth.json'
import ruCommon from './locales/ru/common.json'
import ruReports from './locales/ru/reports.json'
import ukAuth from './locales/uk/auth.json'
import ukCommon from './locales/uk/common.json'
import ukReports from './locales/uk/reports.json'

/** Supported UI languages (docs/frontend-design.md §6). `uk` is the ISO code for Ukrainian. */
export const LANGUAGES = ['en', 'pl', 'uk', 'ru'] as const
export type Language = (typeof LANGUAGES)[number]
export const DEFAULT_LANGUAGE: Language = 'en'

/** Native names, shown the same in every UI language. */
export const LANGUAGE_NAMES: Record<Language, string> = {
  en: 'English',
  pl: 'Polski',
  uk: 'Українська',
  ru: 'Русский',
}

export const resources = {
  en: { common: enCommon, auth: enAuth, reports: enReports },
  pl: { common: plCommon, auth: plAuth, reports: plReports },
  uk: { common: ukCommon, auth: ukAuth, reports: ukReports },
  ru: { common: ruCommon, auth: ruAuth, reports: ruReports },
} as const

const STORAGE_KEY = 'helpdesk.language'

export function isLanguage(value: unknown): value is Language {
  return typeof value === 'string' && (LANGUAGES as readonly string[]).includes(value)
}

/** Stored choice → browser languages → English. The user's saved setting (ui_settings) overrides this after login. */
export function detectLanguage(): Language {
  const stored = localStorage.getItem(STORAGE_KEY)
  if (isLanguage(stored)) return stored
  for (const tag of navigator.languages ?? [navigator.language]) {
    const base = tag.toLowerCase().split('-')[0]
    if (isLanguage(base)) return base
  }
  return DEFAULT_LANGUAGE
}

export function rememberLanguage(language: Language) {
  localStorage.setItem(STORAGE_KEY, language)
  document.documentElement.lang = language
}

void i18n.use(initReactI18next).init({
  resources,
  lng: detectLanguage(),
  fallbackLng: DEFAULT_LANGUAGE,
  supportedLngs: LANGUAGES,
  defaultNS: 'common',
  ns: ['common', 'auth', 'reports'],
  interpolation: { escapeValue: false },
  returnNull: false,
})
document.documentElement.lang = i18n.language

export default i18n
