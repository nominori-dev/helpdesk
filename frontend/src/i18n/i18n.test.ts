import { describe, expect, it } from 'vitest'
import { LANGUAGES, resources } from './index'

type Tree = { [key: string]: string | Tree }

function keys(tree: Tree, prefix = ''): string[] {
  return Object.entries(tree).flatMap(([k, v]) => (typeof v === 'string' ? [prefix + k] : keys(v, `${prefix}${k}.`)))
}

/** Plural suffixes differ per language (en: one/other, pl/uk/ru: one/few/many/other); compare base keys. */
const base = (key: string) => key.replace(/_(zero|one|two|few|many|other)$/, '')

describe('translations', () => {
  const en = resources.en as unknown as Record<string, Tree>

  for (const language of LANGUAGES.filter((l) => l !== 'en')) {
    it(`${language} has every English key`, () => {
      const other = resources[language] as unknown as Record<string, Tree>
      for (const ns of Object.keys(en)) {
        const expected = new Set(keys(en[ns]!).map(base))
        const actual = new Set(keys(other[ns] ?? {}).map(base))
        expect([...expected].filter((k) => !actual.has(k)), `${language}/${ns}`).toEqual([])
      }
    })
  }

  it('slavic languages define the few and many plural forms', () => {
    for (const language of ['pl', 'uk', 'ru'] as const) {
      const reports = resources[language].reports as Record<string, unknown>
      expect(reports).toHaveProperty('count_few')
      expect(reports).toHaveProperty('count_many')
    }
  })
})
