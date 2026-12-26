import { describe, expect, it } from 'vitest'
import type { PerformanceSummary } from '@/lib/api/generated/model'
import { change, findings } from './figures'

const summary = (s: Partial<PerformanceSummary>): PerformanceSummary => ({ measuredMinutes: 60, totalMinutes: 60, restarts: 0, ...s })

describe('performance figures', () => {
  it('judges changes by the direction that is better', () => {
    expect(change({ key: 'latencyP95', unit: 'seconds', better: 'lower' }, 0.3, 0.2)).toMatchObject({ verdict: 'worse' })
    expect(change({ key: 'latencyP95', unit: 'seconds', better: 'lower' }, 0.1, 0.2)).toMatchObject({ ratio: -0.5, verdict: 'better' })
    expect(change({ key: 'availability', unit: 'percent', better: 'higher' }, 0.5, 1)).toMatchObject({ verdict: 'worse' })
    expect(change({ key: 'latencyP95', unit: 'seconds', better: 'lower' }, 0.204, 0.2)?.verdict).toBeNull()
    expect(change({ key: 'requests', unit: 'number' }, 200, 100)).toEqual({ ratio: 1, verdict: null })
    expect(change({ key: 'errorRate', unit: 'percent', better: 'lower' }, 1, 0)).toBeNull()
    expect(change({ key: 'errorRate', unit: 'percent', better: 'lower' }, null, 1)).toBeNull()
  })

  it('finds what needs attention', () => {
    expect(findings(summary({ availability: 1, errorRate: 0.001, latencyP95: 0.2, dbPendingMax: 0 }))).toEqual([])
    const bad = summary({ availability: 0.9, errorRate: 0.04, latencyP95: 0.5, heapAvg: 95, heapLimit: 100, dbPendingMax: 3, restarts: 1 })
    expect(findings(bad, summary({ latencyP95: 0.25 })).map((f) => f.id)).toEqual(['availability', 'errorRate', 'slower', 'heap', 'dbPending', 'restarts'])
  })

  it('uses the average when there are no percentiles', () => {
    expect(findings(summary({ latencyAvg: 2 }), summary({ latencyAvg: 1 })).map((f) => f.id)).toEqual(['latency', 'slower'])
  })
})
