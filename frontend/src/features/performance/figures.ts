import type { Unit } from '@/features/telemetry/metrics'
import type { PerformanceSummary } from '@/lib/api/generated/model'

type FigureKey = Exclude<keyof PerformanceSummary, 'measuredMinutes' | 'totalMinutes' | 'heapLimit' | 'dbLimit'>

/** One line of a report. [better]: which direction is an improvement; without it a change is not judged. */
export interface Figure {
  key: FigureKey
  unit: Unit
  better?: 'lower' | 'higher'
}

export const FIGURE_GROUPS = {
  latency: [
    { key: 'latencyAvg', unit: 'seconds', better: 'lower' },
    { key: 'latencyP50', unit: 'seconds', better: 'lower' },
    { key: 'latencyP95', unit: 'seconds', better: 'lower' },
    { key: 'latencyP99', unit: 'seconds', better: 'lower' },
    { key: 'latencyMax', unit: 'seconds', better: 'lower' },
  ],
  traffic: [
    { key: 'requests', unit: 'number' },
    { key: 'requestRate', unit: 'perSecond' },
    { key: 'requestRatePeak', unit: 'perSecond' },
    { key: 'clientErrors', unit: 'number' },
  ],
  reliability: [
    { key: 'availability', unit: 'percent', better: 'higher' },
    { key: 'errorRate', unit: 'percent', better: 'lower' },
    { key: 'serverErrors', unit: 'number', better: 'lower' },
    { key: 'errorLogs', unit: 'number', better: 'lower' },
    { key: 'restarts', unit: 'number', better: 'lower' },
  ],
  resources: [
    { key: 'cpuAvg', unit: 'percent', better: 'lower' },
    { key: 'cpuMax', unit: 'percent', better: 'lower' },
    { key: 'heapAvg', unit: 'bytes', better: 'lower' },
    { key: 'heapMax', unit: 'bytes', better: 'lower' },
    { key: 'gcShare', unit: 'percent', better: 'lower' },
    { key: 'threadsMax', unit: 'number', better: 'lower' },
    { key: 'dbActiveMax', unit: 'number', better: 'lower' },
    { key: 'dbPendingMax', unit: 'number', better: 'lower' },
  ],
} as const satisfies Record<string, readonly Figure[]>

/** Relative change (0.1 = +10 %) and whether it is worth a colour: more than 5 % in a judged direction. */
export function change(figure: Figure, value?: number | null, before?: number | null): { ratio: number; verdict: 'better' | 'worse' | null } | null {
  if (value == null || before == null || before === 0) return null
  const ratio = (value - before) / before
  if (!figure.better || Math.abs(ratio) <= 0.05) return { ratio, verdict: null }
  return { ratio, verdict: ratio > 0 === (figure.better === 'higher') ? 'better' : 'worse' }
}

export type FindingId = 'availability' | 'errorRate' | 'latency' | 'slower' | 'cpu' | 'heap' | 'gc' | 'dbPending' | 'restarts'

/** What needs attention, with the value it is about. The limits are listed in docs/guide/performance.md. */
export function findings(s: PerformanceSummary, before?: PerformanceSummary | null): { id: FindingId; value: number; unit: Unit }[] {
  const out: { id: FindingId; value: number; unit: Unit }[] = []
  const add = (id: FindingId, unit: Unit, value: number | null | undefined, limit: number) => {
    if (value != null && value > limit) out.push({ id, value, unit })
  }
  if (s.availability != null && s.availability < 0.99) out.push({ id: 'availability', value: s.availability, unit: 'percent' })
  add('errorRate', 'percent', s.errorRate, 0.01)
  add('latency', 'seconds', s.latencyP95 ?? s.latencyAvg, 1)
  add('slower', 'percent', change({ key: 'latencyP95', unit: 'seconds' }, s.latencyP95 ?? s.latencyAvg, s.latencyP95 != null ? before?.latencyP95 : before?.latencyAvg)?.ratio, 0.2)
  add('cpu', 'percent', s.cpuAvg, 0.8)
  add('heap', 'percent', s.heapAvg != null && s.heapLimit ? s.heapAvg / s.heapLimit : null, 0.85)
  add('gc', 'percent', s.gcShare, 0.05)
  add('dbPending', 'number', s.dbPendingMax, 0)
  add('restarts', 'number', s.restarts, 0)
  return out
}
