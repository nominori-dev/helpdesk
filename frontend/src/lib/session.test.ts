import { describe, expect, it } from 'vitest'
import { readUiPreferences } from './session'

describe('readUiPreferences', () => {
  it('falls back to system theme, default accent and no language', () => {
    expect(readUiPreferences({})).toEqual({ theme: 'system', palette: 'DEFAULT', language: undefined })
  })

  it('reads saved values', () => {
    expect(readUiPreferences({ theme: 'dark', palette: 'OCEAN', language: 'pl', other: 1 })).toEqual({
      theme: 'dark',
      palette: 'OCEAN',
      language: 'pl',
    })
  })

  it('ignores unknown values', () => {
    expect(readUiPreferences({ theme: 'DARK', palette: 'NEON', language: 'xx' })).toEqual({
      theme: 'system',
      palette: 'DEFAULT',
      language: undefined,
    })
  })
})
