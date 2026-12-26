import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { createMemoryHistory, createRootRoute, createRoute, createRouter, Outlet, RouterProvider } from '@tanstack/react-router'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import '@/i18n'
import type { PerformanceData, PerformanceSourceDto } from '@/lib/api/generated/model'
import { requireAdmin } from '@/lib/guards'
import { PerformancePage } from './performance-page'
import { PerformanceReportPage } from './report-page'
import { PerformanceSourcePage } from './source-page'

vi.mock('@/features/telemetry/time-chart', () => ({ TimeChart: () => <div data-testid="chart" /> }))

const summary = { measuredMinutes: 60, totalMinutes: 60, restarts: 0, availability: 1, requests: 3600, latencyP95: 0.3, errorRate: 0.05 }
const data: PerformanceData = {
  from: 0, to: 3_600_000, stepSeconds: 60, summary, previous: { ...summary, latencyP95: 0.2 },
  points: [{ at: 0, latencyAvg: 0.1 }], endpoints: [{ method: 'GET', uri: '/api/products', requests: 10, errors: 1, latencyAvg: 0.1, latencyMax: 1, timeShare: 1 }],
}
const info = { id: 5, sourceId: 7, title: 'Load test', from: 0, to: 3_600_000, createdAt: 1, createdBy: 'admin' }
const source: PerformanceSourceDto = { sourceId: 7, projectId: 1, name: 'shop', supported: true, measuring: true, startedAt: 1, lastSuccessAt: Date.now() }

let answers: Record<string, unknown>
let requests: { method: string; path: string; body?: string }[]

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=t'
  requests = []
  answers = {
    'GET /status': { enabled: true, prometheusReady: true }, 'GET /sources': [source], 'GET /reports': [info],
    'GET /reports/5': { info, data }, 'POST /reports': { info, data }, 'GET /sources/7/measurements': data, 'PUT /sources/7': source,
  }
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit = {}) => {
    const method = init.method ?? 'GET'
    const path = url.replace('/internal/api/performance', '').split('?')[0]!
    requests.push({ method, path, body: init.body as string | undefined })
    const me = url.endsWith('/me') ? { username: 'admin', role: 'ADMIN', uiSettings: {} } : []
    return Response.json(answers[`${method} ${path}`] ?? me)
  }))
})
afterEach(() => vi.unstubAllGlobals())

function open(path: string) {
  const root = createRootRoute({ component: Outlet })
  const page = (to: string, component: () => React.ReactNode) => createRoute({ getParentRoute: () => root, path: to, component })
  const router = createRouter({
    history: createMemoryHistory({ initialEntries: [path] }),
    routeTree: root.addChildren([
      page('/telemetry/performance', PerformancePage),
      page('/telemetry/performance/$id', () => <PerformanceSourcePage id={7} />),
      page('/telemetry/performance/reports/$id', () => <PerformanceReportPage id={5} />),
    ]),
  })
  // eslint-disable-next-line @typescript-eslint/no-explicit-any -- a small router, not the app's registered one
  return render(<QueryClientProvider client={new QueryClient()}><RouterProvider router={router as any} /></QueryClientProvider>)
}

it('creates a report from the chosen period and opens it, never asking for a token', async () => {
  const { container } = open('/telemetry/performance/7')
  await userEvent.click(await screen.findByRole('button', { name: 'Create report' }))
  const dialog = await screen.findByRole('dialog')
  expect(document.querySelector('input[type=password]')).toBeNull()
  await userEvent.clear(within(dialog).getByLabelText('Title'))
  await userEvent.type(within(dialog).getByLabelText('Title'), 'Load test')
  await userEvent.click(within(dialog).getByRole('button', { name: 'Create' }))
  expect(await screen.findByRole('heading', { name: 'Load test' })).toBeInTheDocument()
  const sent = requests.find((r) => r.method === 'POST')!
  expect(JSON.parse(sent.body!)).toEqual({ sourceId: 7, title: 'Load test', from: 0, to: 3_600_000 })
  expect(container.querySelector('input[type=password]')).toBeNull()
})

it('shows findings, changes and endpoints of a report', async () => {
  open('/telemetry/performance/reports/5')
  expect(await screen.findByText('5 % of requests ended with a server error.')).toBeInTheDocument()
  const row = screen.getByRole('row', { name: /95th percentile/ })
  expect(within(row).getByText('+50%')).toHaveClass('text-status-failed')
  expect(screen.getByText('GET /api/products')).toBeInTheDocument()
})

it('says when the measurements of a report are gone', async () => {
  answers['GET /reports/5'] = { info, data: { ...data, summary: { ...summary, measuredMinutes: 0 } } }
  open('/telemetry/performance/reports/5')
  expect(await screen.findByText('No measurements left')).toBeInTheDocument()
})

it('switches measuring and explains problems', async () => {
  answers['GET /sources'] = [{ ...source, problem: 'UNAUTHORIZED', problemDetail: 'HTTP 401' }]
  open('/telemetry/performance')
  expect(await screen.findByText(/refuses the access stored/)).toBeInTheDocument()
  await userEvent.click(screen.getByRole('switch', { name: 'Measure shop' }))
  await waitFor(() => expect(requests.find((r) => r.method === 'PUT')?.body).toBe('{"enabled":false}'))
})

it('explains how to enable measuring when the server has no Prometheus', async () => {
  answers['GET /status'] = { enabled: false, prometheusReady: false }
  open('/telemetry/performance')
  expect(await screen.findByText('Performance measuring is not set up')).toBeInTheDocument()
  expect(screen.queryByRole('switch')).toBeNull()
})

it('sends users who are not admins away', () => {
  expect(() => requireAdmin({ context: { me: { role: 'USER' } as never } })).toThrow()
})
