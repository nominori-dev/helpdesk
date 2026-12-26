import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import enAuth from './locales/en/auth.json'
import enBoard from './locales/en/board.json'
import enProjects from './locales/en/projects.json'
import enConnections from './locales/en/connections.json'
import enUsers from './locales/en/users.json'
import enSettings from './locales/en/settings.json'
import enCommon from './locales/en/common.json'
import enReports from './locales/en/reports.json'
import enVault from './locales/en/vault.json'
import enTelemetry from './locales/en/telemetry.json'
import enPerformance from './locales/en/performance.json'
import enSsh from './locales/en/ssh.json'
import enAgents from './locales/en/agents.json'
import enLayout from './locales/en/layout.json'
import enPlugins from './locales/en/plugins.json'
import plAuth from './locales/pl/auth.json'
import plBoard from './locales/pl/board.json'
import plProjects from './locales/pl/projects.json'
import plConnections from './locales/pl/connections.json'
import plUsers from './locales/pl/users.json'
import plSettings from './locales/pl/settings.json'
import plCommon from './locales/pl/common.json'
import plReports from './locales/pl/reports.json'
import plVault from './locales/pl/vault.json'
import plTelemetry from './locales/pl/telemetry.json'
import plPerformance from './locales/pl/performance.json'
import plSsh from './locales/pl/ssh.json'
import plAgents from './locales/pl/agents.json'
import plLayout from './locales/pl/layout.json'
import plPlugins from './locales/pl/plugins.json'
import ruAuth from './locales/ru/auth.json'
import ruBoard from './locales/ru/board.json'
import ruProjects from './locales/ru/projects.json'
import ruConnections from './locales/ru/connections.json'
import ruUsers from './locales/ru/users.json'
import ruSettings from './locales/ru/settings.json'
import ruCommon from './locales/ru/common.json'
import ruReports from './locales/ru/reports.json'
import ruVault from './locales/ru/vault.json'
import ruTelemetry from './locales/ru/telemetry.json'
import ruPerformance from './locales/ru/performance.json'
import ruSsh from './locales/ru/ssh.json'
import ruAgents from './locales/ru/agents.json'
import ruLayout from './locales/ru/layout.json'
import ruPlugins from './locales/ru/plugins.json'
import ukAuth from './locales/uk/auth.json'
import ukBoard from './locales/uk/board.json'
import ukProjects from './locales/uk/projects.json'
import ukConnections from './locales/uk/connections.json'
import ukUsers from './locales/uk/users.json'
import ukSettings from './locales/uk/settings.json'
import ukCommon from './locales/uk/common.json'
import ukReports from './locales/uk/reports.json'
import ukVault from './locales/uk/vault.json'
import ukTelemetry from './locales/uk/telemetry.json'
import ukPerformance from './locales/uk/performance.json'
import ukSsh from './locales/uk/ssh.json'
import ukAgents from './locales/uk/agents.json'
import ukLayout from './locales/uk/layout.json'
import ukPlugins from './locales/uk/plugins.json'

/** Supported UI languages (docs/development/frontend-design.md §6). `uk` is the ISO code for Ukrainian. */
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
  en: { common: enCommon, auth: enAuth, reports: enReports, board: enBoard, projects: enProjects, connections: enConnections, users: enUsers, settings: enSettings, vault: enVault, telemetry: enTelemetry, performance: enPerformance, ssh: enSsh, agents: enAgents, layout: enLayout, plugins: enPlugins },
  pl: { common: plCommon, auth: plAuth, reports: plReports, board: plBoard, projects: plProjects, connections: plConnections, users: plUsers, settings: plSettings, vault: plVault, telemetry: plTelemetry, performance: plPerformance, ssh: plSsh, agents: plAgents, layout: plLayout, plugins: plPlugins },
  uk: { common: ukCommon, auth: ukAuth, reports: ukReports, board: ukBoard, projects: ukProjects, connections: ukConnections, users: ukUsers, settings: ukSettings, vault: ukVault, telemetry: ukTelemetry, performance: ukPerformance, ssh: ukSsh, agents: ukAgents, layout: ukLayout, plugins: ukPlugins },
  ru: { common: ruCommon, auth: ruAuth, reports: ruReports, board: ruBoard, projects: ruProjects, connections: ruConnections, users: ruUsers, settings: ruSettings, vault: ruVault, telemetry: ruTelemetry, performance: ruPerformance, ssh: ruSsh, agents: ruAgents, layout: ruLayout, plugins: ruPlugins },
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
  ns: ['common', 'auth', 'reports', 'board', 'projects', 'connections', 'users', 'settings'],
  interpolation: { escapeValue: false },
  returnNull: false,
})
document.documentElement.lang = i18n.language

export default i18n
