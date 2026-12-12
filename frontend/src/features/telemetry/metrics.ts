/**
 * Turns raw Prometheus scrapes (as streamed by a live session) into chart series: plain values, per-second rates of
 * counters, histogram quantiles and averages. All of it runs in the browser on a short rolling window; nothing is
 * stored (ADR-0008).
 */

export interface Sample {
  name: string
  labels: Record<string, string>
  value: number
}

export interface Scrape {
  at: number
  types: Record<string, string>
  samples: Sample[]
}

/** value: current value; rate: per second (counters); p50/p95/p99: histogram quantiles; avg: Δsum / Δcount. */
export type Aggregation = 'value' | 'rate' | 'p50' | 'p95' | 'p99' | 'avg'
export type Unit = 'number' | 'bytes' | 'seconds' | 'percent' | 'perSecond'
export type ChartKind = 'line' | 'stat'

/** One dashboard panel. Saved as JSON on the source; keep fields backward compatible. */
export interface PanelSpec {
  id: string
  title: string
  /** Metric name; for p*, avg the histogram/summary base name (without _bucket/_sum/_count). */
  metric: string
  agg: Aggregation
  /** Only samples whose labels have these values. */
  filter?: Record<string, string>
  /** One series per value of this label; otherwise everything is summed into one series. */
  by?: string
  unit: Unit
  chart: ChartKind
}

export interface Dashboard {
  version: 1
  panels: PanelSpec[]
}

/** Series name → value at one point in time (null: no data, e.g. before the second scrape for rates). */
export type Point = Record<string, number | null>

const matches = (s: Sample, name: string, filter?: Record<string, string>) =>
  s.name === name && (!filter || Object.entries(filter).every(([k, v]) => s.labels[k] === v))

function grouped(scrape: Scrape, name: string, filter: Record<string, string> | undefined, by: string | undefined, extra?: string) {
  const out = new Map<string, number>()
  for (const s of scrape.samples) {
    if (!matches(s, name, filter) || !Number.isFinite(s.value)) continue
    const key = [by ? s.labels[by] ?? '' : '', extra ? s.labels[extra] ?? '' : ''].join('\u0000')
    out.set(key, (out.get(key) ?? 0) + s.value)
  }
  return out
}

const seriesName = (key: string) => key.split('\u0000')[0] || 'total'

/** Per-second increase between two counter readings; a reset (process restart) counts from zero. */
export function counterRate(prev: number, cur: number, seconds: number): number {
  if (seconds <= 0) return 0
  return (cur >= prev ? cur - prev : cur) / seconds
}

/** Quantile from cumulative histogram buckets (upper bound → count), like Prometheus' histogram_quantile. */
export function histogramQuantile(q: number, buckets: [number, number][]): number | null {
  const sorted = [...buckets].sort((a, b) => a[0] - b[0])
  if (sorted.length === 0) return null
  const total = sorted[sorted.length - 1]![1]
  if (total <= 0) return null
  const rank = q * total
  let prevBound = 0
  let prevCount = 0
  for (const [bound, count] of sorted) {
    if (count >= rank) {
      if (!Number.isFinite(bound)) return prevBound // in the +Inf bucket: the highest finite bound
      if (count === prevCount) return bound
      return prevBound + ((bound - prevBound) * (rank - prevCount)) / (count - prevCount)
    }
    prevBound = Number.isFinite(bound) ? bound : prevBound
    prevCount = count
  }
  return prevBound
}

/** The values of [panel] at [cur], given the scrape before it. */
export function evaluate(panel: PanelSpec, prev: Scrape | undefined, cur: Scrape): Point {
  const { metric, filter, by } = panel
  const seconds = prev ? (cur.at - prev.at) / 1000 : 0
  switch (panel.agg) {
    case 'value': {
      const point: Point = {}
      grouped(cur, metric, filter, by).forEach((v, k) => { point[seriesName(k)] = v })
      return point
    }
    case 'rate': {
      const now = grouped(cur, metric, filter, by)
      const before = prev ? grouped(prev, metric, filter, by) : undefined
      const point: Point = {}
      now.forEach((v, k) => {
        const p = before?.get(k)
        point[seriesName(k)] = p === undefined ? null : counterRate(p, v, seconds)
      })
      return point
    }
    case 'avg': {
      const sum = grouped(cur, `${metric}_sum`, filter, by)
      const count = grouped(cur, `${metric}_count`, filter, by)
      const sumBefore = prev ? grouped(prev, `${metric}_sum`, filter, by) : undefined
      const countBefore = prev ? grouped(prev, `${metric}_count`, filter, by) : undefined
      const point: Point = {}
      sum.forEach((s, k) => {
        const dc = (count.get(k) ?? 0) - (countBefore?.get(k) ?? NaN)
        const ds = s - (sumBefore?.get(k) ?? NaN)
        point[seriesName(k)] = Number.isFinite(dc) && dc > 0 ? ds / dc : null
      })
      return point
    }
    default: {
      const q = panel.agg === 'p50' ? 0.5 : panel.agg === 'p95' ? 0.95 : 0.99
      const now = grouped(cur, `${metric}_bucket`, filter, by, 'le')
      const before = prev ? grouped(prev, `${metric}_bucket`, filter, by, 'le') : undefined
      const buckets = new Map<string, [number, number][]>()
      now.forEach((v, k) => {
        const [group, le] = k.split('\u0000') as [string, string]
        const p = before?.get(k)
        if (p === undefined) return
        const bound = le === '+Inf' ? Infinity : Number(le)
        const list = buckets.get(group) ?? []
        list.push([bound, v >= p ? v - p : v])
        buckets.set(group, list)
      })
      const point: Point = {}
      buckets.forEach((list, group) => { point[group || 'total'] = histogramQuantile(q, list) })
      return point
    }
  }
}

/** Metric family names in a scrape, without the histogram/summary suffixes, sorted. */
export function metricNames(scrape: Scrape | undefined): string[] {
  if (!scrape) return []
  const names = new Set<string>()
  for (const s of scrape.samples) names.add(s.name.replace(/_(bucket|sum|count|created)$/, ''))
  return [...names].sort()
}

/** Label names used by a metric (le excluded). */
export function labelNames(scrape: Scrape | undefined, metric: string): string[] {
  if (!scrape) return []
  const names = new Set<string>()
  for (const s of scrape.samples) {
    if (s.name === metric || s.name.startsWith(`${metric}_`)) Object.keys(s.labels).forEach((l) => l !== 'le' && names.add(l))
  }
  return [...names].sort()
}

let seq = 0
const id = () => `p${Date.now().toString(36)}${(seq++).toString(36)}`

/** Ready-made panels for a Spring Boot application with Micrometer's Prometheus registry. */
export function springPresets(): PanelSpec[] {
  const p = (title: string, rest: Omit<PanelSpec, 'id' | 'title'>): PanelSpec => ({ id: id(), title, ...rest })
  return [
    p('Uptime', { metric: 'process_uptime_seconds', agg: 'value', unit: 'seconds', chart: 'stat' }),
    p('HTTP requests', { metric: 'http_server_requests_seconds_count', agg: 'rate', by: 'status', unit: 'perSecond', chart: 'line' }),
    p('HTTP server errors', { metric: 'http_server_requests_seconds_count', agg: 'rate', filter: { outcome: 'SERVER_ERROR' }, by: 'uri', unit: 'perSecond', chart: 'line' }),
    p('HTTP latency (avg)', { metric: 'http_server_requests_seconds', agg: 'avg', unit: 'seconds', chart: 'line' }),
    p('HTTP latency (p95)', { metric: 'http_server_requests_seconds', agg: 'p95', unit: 'seconds', chart: 'line' }),
    p('Heap used', { metric: 'jvm_memory_used_bytes', agg: 'value', filter: { area: 'heap' }, unit: 'bytes', chart: 'line' }),
    p('Non-heap used', { metric: 'jvm_memory_used_bytes', agg: 'value', filter: { area: 'nonheap' }, unit: 'bytes', chart: 'line' }),
    p('CPU', { metric: 'process_cpu_usage', agg: 'value', unit: 'percent', chart: 'line' }),
    p('GC time', { metric: 'jvm_gc_pause_seconds_sum', agg: 'rate', unit: 'percent', chart: 'line' }),
    p('Live threads', { metric: 'jvm_threads_live_threads', agg: 'value', unit: 'number', chart: 'line' }),
    p('DB connections', { metric: 'hikaricp_connections_active', agg: 'value', by: 'pool', unit: 'number', chart: 'line' }),
    p('Log events', { metric: 'logback_events_total', agg: 'rate', by: 'level', unit: 'perSecond', chart: 'line' }),
  ]
}

export function newPanel(): PanelSpec {
  return { id: id(), title: '', metric: '', agg: 'value', unit: 'number', chart: 'line' }
}

/** The saved dashboard of a source, or the defaults for its kind. */
export function parseDashboard(raw: string | null | undefined, kind: string): Dashboard {
  if (raw) {
    try {
      const parsed = JSON.parse(raw) as Dashboard
      if (parsed && Array.isArray(parsed.panels)) return { version: 1, panels: parsed.panels }
    } catch {
      // fall through to the defaults
    }
  }
  return { version: 1, panels: kind === 'SPRING_ACTUATOR' ? springPresets() : [] }
}

/** Formats a value in [unit] for axes and stat panels. */
export function formatValue(value: number | null | undefined, unit: Unit, locale?: string): string {
  if (value === null || value === undefined || !Number.isFinite(value)) return '—'
  const num = (v: number, digits = 2) => new Intl.NumberFormat(locale, { maximumFractionDigits: digits }).format(v)
  switch (unit) {
    case 'bytes': {
      const units = ['B', 'KiB', 'MiB', 'GiB', 'TiB']
      let v = value
      let i = 0
      while (Math.abs(v) >= 1024 && i < units.length - 1) { v /= 1024; i++ }
      return `${num(v, 1)} ${units[i]}`
    }
    case 'seconds':
      if (Math.abs(value) >= 86_400) return `${num(value / 86_400, 1)} d`
      if (Math.abs(value) >= 3_600) return `${num(value / 3_600, 1)} h`
      if (Math.abs(value) >= 60) return `${num(value / 60, 1)} min`
      if (Math.abs(value) >= 1) return `${num(value, 2)} s`
      return `${num(value * 1000, 1)} ms`
    case 'percent':
      return `${num(value * 100, 1)} %`
    case 'perSecond':
      return `${num(value, 2)}/s`
    default:
      return num(value)
  }
}
