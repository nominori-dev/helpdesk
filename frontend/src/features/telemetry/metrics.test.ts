import { describe, expect, it } from 'vitest'
import { counterRate, evaluate, formatValue, histogramQuantile, labelNames, metricNames, type PanelSpec, parseDashboard, type Scrape } from './metrics'

const scrape = (at: number, samples: [string, Record<string, string>, number][]): Scrape => ({
  at, types: {}, samples: samples.map(([name, labels, value]) => ({ name, labels, value })),
})

const panel = (p: Partial<PanelSpec>): PanelSpec => ({ id: 'x', title: '', metric: '', agg: 'value', unit: 'number', chart: 'line', ...p })

describe('metrics', () => {
  it('sums values, filtered and grouped by a label', () => {
    const s = scrape(0, [
      ['jvm_memory_used_bytes', { area: 'heap', id: 'eden' }, 10],
      ['jvm_memory_used_bytes', { area: 'heap', id: 'old' }, 5],
      ['jvm_memory_used_bytes', { area: 'nonheap', id: 'meta' }, 7],
    ])
    expect(evaluate(panel({ metric: 'jvm_memory_used_bytes', filter: { area: 'heap' } }), undefined, s)).toEqual({ total: 15 })
    expect(evaluate(panel({ metric: 'jvm_memory_used_bytes', by: 'area' }), undefined, s)).toEqual({ heap: 15, nonheap: 7 })
  })

  it('computes counter rates and survives resets', () => {
    const p = panel({ metric: 'req_total', agg: 'rate', by: 'status' })
    const a = scrape(0, [['req_total', { status: '200' }, 100]])
    const b = scrape(5000, [['req_total', { status: '200' }, 150], ['req_total', { status: '500' }, 2]])
    expect(evaluate(p, undefined, a)).toEqual({ 200: null })
    expect(evaluate(p, a, b)).toEqual({ 200: 10, 500: null })
    expect(counterRate(100, 20, 10)).toBe(2)
  })

  it('computes histogram quantiles from bucket increases', () => {
    expect(histogramQuantile(0.5, [[0.1, 50], [0.5, 100], [Infinity, 100]])).toBeCloseTo(0.1)
    expect(histogramQuantile(0.95, [[0.1, 50], [0.5, 100], [Infinity, 100]])).toBeCloseTo(0.46)
    expect(histogramQuantile(0.99, [[0.1, 0], [Infinity, 10]])).toBe(0.1)
    const p = panel({ metric: 'lat', agg: 'p95' })
    const a = scrape(0, [['lat_bucket', { le: '0.1' }, 0], ['lat_bucket', { le: '1' }, 0], ['lat_bucket', { le: '+Inf' }, 0]])
    const b = scrape(1000, [['lat_bucket', { le: '0.1' }, 10], ['lat_bucket', { le: '1' }, 20], ['lat_bucket', { le: '+Inf' }, 20]])
    expect(evaluate(p, a, b).total).toBeCloseTo(0.1 + 0.9 * (19 - 10) / 10)
  })

  it('computes averages from sum and count increases', () => {
    const p = panel({ metric: 'lat', agg: 'avg' })
    const a = scrape(0, [['lat_sum', {}, 1], ['lat_count', {}, 10]])
    const b = scrape(1000, [['lat_sum', {}, 3], ['lat_count', {}, 20]])
    expect(evaluate(p, a, b)).toEqual({ total: 0.2 })
  })

  it('lists metric and label names', () => {
    const s = scrape(0, [['lat_bucket', { le: '1', uri: '/' }, 1], ['lat_count', { uri: '/' }, 1], ['up', {}, 1]])
    expect(metricNames(s)).toEqual(['lat', 'up'])
    expect(labelNames(s, 'lat')).toEqual(['uri'])
  })

  it('formats units and falls back to presets for broken dashboards', () => {
    expect(formatValue(1536, 'bytes', 'en')).toBe('1.5 KiB')
    expect(formatValue(0.0123, 'seconds', 'en')).toBe('12.3 ms')
    expect(formatValue(0.25, 'percent', 'en')).toBe('25 %')
    expect(formatValue(null, 'number')).toBe('—')
    expect(parseDashboard('not json', 'SPRING_ACTUATOR').panels.length).toBeGreaterThan(5)
    expect(parseDashboard(null, 'PROMETHEUS').panels).toEqual([])
  })
})
