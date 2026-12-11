import { useEffect, useRef } from 'react'
import { cn } from '@/lib/utils'

/**
 * Login background (docs/development/frontend-design.md §4.3): bugs drawn into a tiny offscreen buffer (one pixel per glyph
 * cell) and re-rendered as monospace glyphs whose density follows the buffer's alpha — an "ASCII swarm".
 * Bugs wander on smooth paths, steer away from the pointer, fade near the edges and under the login card,
 * and scatter outwards when `scatter` turns true.
 */

const RAMP = ' .·:-=+*#%@'
const CELL = 10 // CSS px per glyph cell

interface Bug {
  x: number
  y: number
  angle: number
  speed: number
  size: number
  phase: number
  seed: number
}

interface Props {
  className?: string
  /** Bugs fly out and fade, e.g. after a successful login. */
  scatter?: boolean
  /** Size of the calm area around the centred card, in CSS px. */
  hole?: { width: number; height: number }
}

const smoothstep = (a: number, b: number, x: number) => {
  const t = Math.min(1, Math.max(0, (x - a) / (b - a)))
  return t * t * (3 - 2 * t)
}

function makeBugs(cols: number, rows: number): Bug[] {
  const count = Math.round(Math.min(11, Math.max(5, (cols * rows) / 2600)))
  return Array.from({ length: count }, (_, i) => ({
    x: Math.random() * cols,
    y: Math.random() * rows,
    angle: Math.random() * Math.PI * 2,
    speed: 2.2 + Math.random() * 2.4, // cells per second
    size: 8 + Math.random() * 6, // body length in cells
    phase: Math.random() * Math.PI * 2,
    seed: i * 17.13 + Math.random() * 100,
  }))
}

function drawBug(b: CanvasRenderingContext2D, bug: Bug) {
  const L = bug.size
  const W = L * 0.58
  b.save()
  b.translate(bug.x, bug.y)
  b.rotate(bug.angle)

  // legs: three per side, alternating tripod gait
  b.strokeStyle = 'rgba(255,255,255,0.75)'
  b.lineWidth = 0.75
  for (let i = 0; i < 3; i++) {
    const along = (i - 1) * L * 0.24
    for (const side of [-1, 1]) {
      const swing = Math.sin(bug.phase + i * 2.1 + (side > 0 ? Math.PI : 0)) * 0.45
      const knee = { x: along + Math.cos(side * 1.2 + swing) * W * 0.55, y: side * (W * 0.45 + W * 0.25) }
      const foot = { x: knee.x + Math.cos(side * 0.9 + swing) * W * 0.5 - L * 0.08, y: knee.y + side * W * 0.35 }
      b.beginPath()
      b.moveTo(along, side * W * 0.3)
      b.lineTo(knee.x, knee.y)
      b.lineTo(foot.x, foot.y)
      b.stroke()
    }
  }

  // antennae
  b.lineWidth = 0.6
  for (const side of [-1, 1]) {
    const wave = Math.sin(bug.phase * 0.5 + side) * 0.25
    b.beginPath()
    b.moveTo(L * 0.62, side * W * 0.12)
    b.quadraticCurveTo(L * 0.85, side * W * (0.35 + wave), L * 0.98, side * W * (0.6 + wave))
    b.stroke()
  }

  // body: shaded shell (radial gradient gives the glyph density its volume)
  const shell = b.createRadialGradient(-L * 0.08, -W * 0.12, W * 0.05, 0, 0, L * 0.55)
  shell.addColorStop(0, 'rgba(255,255,255,1)')
  shell.addColorStop(0.55, 'rgba(255,255,255,0.78)')
  shell.addColorStop(1, 'rgba(255,255,255,0.32)')
  b.fillStyle = shell
  b.beginPath()
  b.ellipse(-L * 0.05, 0, L * 0.45, W * 0.5, 0, 0, Math.PI * 2)
  b.fill()

  // head
  b.fillStyle = 'rgba(255,255,255,0.9)'
  b.beginPath()
  b.ellipse(L * 0.48, 0, L * 0.14, W * 0.27, 0, 0, Math.PI * 2)
  b.fill()

  // wing split
  b.globalCompositeOperation = 'destination-out'
  b.strokeStyle = 'rgba(0,0,0,0.55)'
  b.lineWidth = 0.7
  b.beginPath()
  b.moveTo(L * 0.32, 0)
  b.lineTo(-L * 0.48, 0)
  b.stroke()
  b.restore()
}

export function AsciiBugs({ className, scatter = false, hole = { width: 440, height: 460 } }: Props) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const scatterRef = useRef(scatter)
  scatterRef.current = scatter

  useEffect(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d')
    const buffer = document.createElement('canvas')
    const b = buffer.getContext('2d', { willReadFrequently: true })
    if (!ctx || !b) return

    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    let cols = 0
    let rows = 0
    let bugs: Bug[] = []
    let dust: Float32Array = new Float32Array(0)
    let color = '#000'
    let frame = 0
    let raf = 0
    let last = performance.now()
    let scatterStart = 0
    const pointer = { x: -1e4, y: -1e4 }

    const readColor = () => {
      color = getComputedStyle(document.documentElement).getPropertyValue('--foreground').trim() || '#000'
    }

    const resize = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      const w = canvas.clientWidth
      const h = canvas.clientHeight
      canvas.width = Math.round(w * dpr)
      canvas.height = Math.round(h * dpr)
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
      ctx.font = `${CELL * 1.05}px "Geist Mono Variable", ui-monospace, monospace`
      ctx.textBaseline = 'top'
      const nextCols = Math.ceil(w / CELL)
      const nextRows = Math.ceil(h / CELL)
      if (!bugs.length) bugs = makeBugs(nextCols, nextRows)
      cols = nextCols
      rows = nextRows
      buffer.width = cols
      buffer.height = rows
      // sparse static "dust" so the field never looks empty
      dust = new Float32Array(cols * rows)
      for (let i = 0; i < dust.length; i++) dust[i] = Math.random() < 0.012 ? 0.05 + Math.random() * 0.08 : 0
    }

    const update = (dt: number, t: number) => {
      const cx = cols / 2
      const cy = rows / 2
      const scattering = scatterRef.current
      if (scattering && !scatterStart) scatterStart = t
      for (const bug of bugs) {
        if (scattering) {
          const away = Math.atan2(bug.y - cy, bug.x - cx)
          bug.angle += Math.atan2(Math.sin(away - bug.angle), Math.cos(away - bug.angle)) * Math.min(1, dt * 6)
          bug.speed = Math.min(bug.speed * (1 + dt * 4), 120)
        } else {
          // wander: two slow sines per bug give smooth, non-repeating curves
          bug.angle += (Math.sin(t * 0.00041 + bug.seed) * 0.9 + Math.sin(t * 0.00113 + bug.seed * 1.7) * 0.5) * dt
          const dx = bug.x - pointer.x
          const dy = bug.y - pointer.y
          const dist = Math.hypot(dx, dy)
          if (dist < 16) {
            const away = Math.atan2(dy, dx)
            bug.angle += Math.atan2(Math.sin(away - bug.angle), Math.cos(away - bug.angle)) * dt * 5
          }
        }
        const pace = scattering ? 1 : dist01(bug, pointer) < 16 ? 2.2 : 1
        bug.x += Math.cos(bug.angle) * bug.speed * pace * dt
        bug.y += Math.sin(bug.angle) * bug.speed * pace * dt
        bug.phase += dt * bug.speed * pace * 1.6
        if (!scattering) {
          const m = bug.size * 1.5
          if (bug.x < -m) bug.x = cols + m
          if (bug.x > cols + m) bug.x = -m
          if (bug.y < -m) bug.y = rows + m
          if (bug.y > rows + m) bug.y = -m
        }
      }
    }

    const dist01 = (bug: Bug, p: { x: number; y: number }) => Math.hypot(bug.x - p.x, bug.y - p.y)

    const render = (t: number) => {
      b.clearRect(0, 0, cols, rows)
      for (const bug of bugs) drawBug(b, bug)
      const data = b.getImageData(0, 0, cols, rows).data
      const w = canvas.clientWidth
      const h = canvas.clientHeight
      ctx.clearRect(0, 0, w, h)
      ctx.fillStyle = color

      const fadeOut = scatterStart ? Math.max(0, 1 - (t - scatterStart) / 700) : 1
      const holeX = hole.width / 2 / CELL
      const holeY = hole.height / 2 / CELL
      const edge = Math.max(cols, rows) * 0.08
      const twinkle = Math.floor(t / 450)

      for (let y = 0; y < rows; y++) {
        const edgeY = smoothstep(0, edge, Math.min(y, rows - 1 - y))
        const ny = (y - rows / 2) / holeY
        for (let x = 0; x < cols; x++) {
          const i = y * cols + x
          let a = data[i * 4 + 3]! / 255
          const d = dust[i]!
          if (a < 0.04 && d === 0) continue
          const nx = (x - cols / 2) / holeX
          const inHole = 1 - smoothstep(0.75, 1.15, Math.hypot(nx, ny))
          const mask = smoothstep(0, edge, Math.min(x, cols - 1 - x)) * edgeY * (1 - inHole * 0.85)
          if (a < 0.04) {
            // dust twinkles slowly; a few cells switch on and off over time
            if ((i * 7919 + twinkle) % 5 === 0) continue
            a = d
          }
          a *= mask * fadeOut
          if (a < 0.03) continue
          const glyph = RAMP[Math.min(RAMP.length - 1, Math.max(1, Math.round(a * (RAMP.length - 1))))]!
          ctx.globalAlpha = 0.18 + a * 0.82
          ctx.fillText(glyph, x * CELL, y * CELL)
        }
      }
      ctx.globalAlpha = 1
    }

    const loop = (now: number) => {
      const dt = Math.min(0.05, (now - last) / 1000)
      last = now
      if (frame++ % 30 === 0) readColor()
      update(dt, now)
      render(now)
      raf = requestAnimationFrame(loop)
    }

    const onPointer = (e: PointerEvent) => {
      const rect = canvas.getBoundingClientRect()
      pointer.x = (e.clientX - rect.left) / CELL
      pointer.y = (e.clientY - rect.top) / CELL
    }
    const onLeave = () => {
      pointer.x = -1e4
      pointer.y = -1e4
    }

    readColor()
    resize()
    const ro = new ResizeObserver(resize)
    ro.observe(canvas)
    if (reduced) {
      render(performance.now())
    } else {
      window.addEventListener('pointermove', onPointer)
      document.addEventListener('pointerleave', onLeave)
      raf = requestAnimationFrame(loop)
    }
    return () => {
      cancelAnimationFrame(raf)
      ro.disconnect()
      window.removeEventListener('pointermove', onPointer)
      document.removeEventListener('pointerleave', onLeave)
    }
  }, [hole.width, hole.height])

  return <canvas ref={canvasRef} aria-hidden className={cn('pointer-events-none block size-full select-none', className)} />
}
