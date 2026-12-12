import { useEffect, useRef } from 'react'
import uPlot from 'uplot'
import 'uplot/dist/uPlot.min.css'
import { formatValue, type Unit } from './metrics'

/** Line colours: the app's status palette plus a few neutral hues, readable on light and dark. */
const COLORS = ['#3b82f6', '#22c55e', '#f59e0b', '#ef4444', '#a855f7', '#14b8a6', '#ec4899', '#64748b']

export interface ChartData {
  /** Epoch seconds. */
  x: number[]
  series: { name: string; values: (number | null)[] }[]
}

/** A small streaming time-series chart (uPlot), sized to its container. */
export function TimeChart({ data, unit, height = 160, locale }: { data: ChartData; unit: Unit; height?: number; locale?: string }) {
  const host = useRef<HTMLDivElement>(null)
  const plot = useRef<uPlot | null>(null)
  const names = data.series.map((s) => s.name).join('\u0000')

  // (Re)build when the set of series changes; otherwise only push new data.
  useEffect(() => {
    const el = host.current
    if (!el) return
    const axis = getComputedStyle(el).color
    const grid = 'color-mix(in oklab, currentColor 12%, transparent)'
    const opts: uPlot.Options = {
      width: el.clientWidth || 300,
      height,
      legend: { show: data.series.length > 1, live: false },
      cursor: { drag: { x: false, y: false } },
      scales: { x: { time: true } },
      axes: [
        { stroke: axis, grid: { stroke: grid }, ticks: { stroke: grid } },
        { stroke: axis, grid: { stroke: grid }, ticks: { stroke: grid }, size: 70, values: (_u, vals) => vals.map((v) => formatValue(v, unit, locale)) },
      ],
      series: [
        {},
        ...data.series.map((s, i) => ({
          label: s.name,
          stroke: COLORS[i % COLORS.length],
          width: 1.5,
          spanGaps: false,
          value: (_u: uPlot, v: number | null) => formatValue(v, unit, locale),
        })),
      ],
    }
    plot.current?.destroy()
    plot.current = new uPlot(opts, toAligned(data), el)
    const resize = new ResizeObserver(() => plot.current?.setSize({ width: el.clientWidth, height }))
    resize.observe(el)
    return () => {
      resize.disconnect()
      plot.current?.destroy()
      plot.current = null
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- rebuilt only when series names, unit or size change
  }, [names, unit, height, locale])

  useEffect(() => {
    plot.current?.setData(toAligned(data))
  }, [data])

  return <div ref={host} className="w-full text-muted-foreground" />
}

function toAligned(data: ChartData): uPlot.AlignedData {
  return [data.x, ...data.series.map((s) => s.values)] as uPlot.AlignedData
}
