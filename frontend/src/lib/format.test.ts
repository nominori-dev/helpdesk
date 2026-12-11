import { describe, expect, it } from 'vitest'
import { formatDuration, formatRelative } from './format'

describe('format', () => {
  const now = Date.parse('2026-12-11T12:00:00Z')

  it('formats relative times in the UI language', () => {
    expect(formatRelative('2026-12-11T11:57:00Z', 'en', now)).toBe('3 minutes ago')
    expect(formatRelative('2026-12-11T11:57:00Z', 'pl', now)).toBe('3 minuty temu')
  })

  it('formats lockout durations', () => {
    expect(formatDuration(65, 'en')).toBe('1 min 5 sec')
    expect(formatDuration(0, 'en')).toBe('0 sec')
  })
})
