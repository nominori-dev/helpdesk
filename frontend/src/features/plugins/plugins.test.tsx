import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { createMemoryHistory, createRootRoute, createRouter, RouterProvider } from '@tanstack/react-router'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ReactNode } from 'react'
import { beforeEach, expect, it, vi } from 'vitest'
import '@/i18n'
import { ApiError } from '@/lib/api/http'
import type { PluginUiDto } from '@/lib/api/generated/model'
import { pluginUiRender } from '@/lib/api/generated/plugin-ui/plugin-ui'
import { COMPONENTS, PluginView } from './components'
import { PluginPanel } from './plugin-panel'
import type { UiNode } from './ui-nodes.gen'

vi.mock('@/lib/api/generated/plugin-ui/plugin-ui', async (original) => ({ ...(await original()), pluginUiRender: vi.fn() }))
const answer = vi.mocked(pluginUiRender)
beforeEach(() => answer.mockReset())

function show(ui: ReactNode, role = 'ADMIN') {
  const client = new QueryClient()
  client.setQueryData(['/internal/api/me'], { id: 1, username: 'a', role, uiSettings: {} })
  const router = createRouter({ routeTree: createRootRoute({ component: () => <>{ui}</> }), history: createMemoryHistory() })
  return render(<QueryClientProvider client={client}><RouterProvider router={router} /></QueryClientProvider>)
}

const ui: PluginUiDto = { plugin: 'jira', pluginName: 'Jira', icon: 'plug', key: 'issues', slot: 'report.sidebar', title: 'Issues' }
const view = (node: UiNode) => ({ view: node as never, toast: null })

const GALLERY: UiNode = {
  type: 'Stack', children: [
    { type: 'Heading', text: 'heading' }, { type: 'Text', text: 'plain <b>text</b>', tone: 'danger' },
    { type: 'Markdown', text: '**bold** ![pixel](https://tracker.example.com/p.png)' }, { type: 'Code', text: 'code' }, { type: 'Divider' },
    { type: 'Row', children: [{ type: 'Badge', text: 'badge', tone: 'success' }, { type: 'Link', text: 'site', href: 'https://example.com' }, { type: 'Link', text: 'report', reportId: 7 }] },
    { type: 'Grid', columns: '3', children: [{ type: 'Card', title: 'card', children: [{ type: 'Stat', label: 'stat', value: '12', hint: 'hint' }] }] },
    { type: 'KeyValue', items: [{ label: 'key', value: 'value' }] },
    { type: 'Table', columns: [{ label: 'column' }, { label: 'votes', align: 'right' }], rows: [{ cells: ['cell', '3'], reportId: 9 }] },
    { type: 'List', items: [{ title: 'item', description: 'second line', badge: 'done', href: 'https://example.com/item' }] },
    { type: 'Progress', value: 42, label: 'progress' }, { type: 'BarChart', items: [{ label: 'bar', value: 5 }, { label: 'none', value: 0 }] },
    { type: 'Callout', title: 'callout', text: 'message', tone: 'warning' }, { type: 'EmptyState', title: 'empty' },
    { type: 'Button', label: 'button', action: 'go' },
    { type: 'Form', action: 'save', children: [
      { type: 'TextField', name: 'a', label: 'text field' }, { type: 'SelectField', name: 'b', label: 'select field', options: [{ value: 'x', label: 'X' }] },
      { type: 'SwitchField', name: 'c', label: 'switch field' },
    ] },
  ],
}

it('renders every component, and text only as text', async () => {
  const types = new Set(JSON.stringify(GALLERY).match(/"type":"(\w+)"/g)!.map((m) => m.slice(8, -1)))
  expect([...types].sort()).toEqual(Object.keys(COMPONENTS).sort())
  const { container } = show(<PluginView view={GALLERY} actions={{ run: () => {}, pending: null }} />)
  expect(await screen.findByText('plain <b>text</b>')).toBeInTheDocument()
  for (const text of ['heading', 'code', 'badge', 'card', 'stat', 'value', 'column', 'item', 'bar', 'callout', 'empty']) expect(screen.getByText(text)).toBeInTheDocument()
  expect(container.querySelector('img')).toBeNull()
  expect(screen.getByRole('link', { name: 'site' })).toHaveAttribute('rel', 'noreferrer')
  expect(screen.getByRole('link', { name: 'cell' })).toHaveAttribute('href', '/reports/9')
  expect(screen.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '42')
})

it('sends a form to the plugin once it is complete and shows the view it answers with', async () => {
  answer.mockResolvedValueOnce(view({ type: 'Form', action: 'link', submitLabel: 'Link', children: [
    { type: 'TextField', name: 'key', label: 'Issue', required: true }, { type: 'SwitchField', name: 'notify', label: 'Notify', value: true },
  ] }))
  show(<PluginPanel ui={ui} reportId={7} />)
  expect(await screen.findByRole('heading', { name: 'Issues' })).toBeInTheDocument()
  expect(screen.getByText('Jira')).toBeInTheDocument()
  await userEvent.click(await screen.findByRole('button', { name: 'Link' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Required')
  expect(answer).toHaveBeenCalledTimes(1)

  answer.mockResolvedValueOnce(view({ type: 'Text', text: 'Linked to A-1' }))
  await userEvent.type(screen.getByRole('textbox', { name: /Issue/ }), 'A-1')
  await userEvent.click(screen.getByRole('button', { name: 'Link' }))
  expect(await screen.findByText('Linked to A-1')).toBeInTheDocument()
  expect(answer).toHaveBeenLastCalledWith('jira', 'issues', expect.objectContaining({ reportId: 7, action: 'link', values: { key: 'A-1', notify: 'true' } }))
})

it('asks before a dangerous action and keeps the view when it fails', async () => {
  answer.mockResolvedValueOnce(view({ type: 'Button', label: 'Remove', action: 'remove', variant: 'danger' }))
  show(<PluginPanel ui={ui} reportId={7} />)
  await userEvent.click(await screen.findByRole('button', { name: 'Remove' }))
  expect(answer).toHaveBeenCalledTimes(1)
  answer.mockRejectedValueOnce(new ApiError({ status: 502, detail: 'boom' }))
  await userEvent.click((await screen.findAllByRole('button', { name: 'Remove' })).at(-1)!)
  await waitFor(() => expect(answer).toHaveBeenCalledTimes(2))
  expect(await screen.findByRole('button', { name: 'Remove' })).toBeEnabled()
})

it('explains a failure to admins only, and can be retried', async () => {
  answer.mockRejectedValueOnce(new ApiError({ status: 502, detail: 'HTTP 500 from the plugin' }))
  const { unmount } = show(<PluginPanel ui={ui} reportId={7} />)
  expect(await screen.findByText('HTTP 500 from the plugin')).toBeInTheDocument()
  answer.mockResolvedValueOnce(view({ type: 'Text', text: 'back' }))
  await userEvent.click(screen.getByRole('button', { name: 'Retry' }))
  expect(await screen.findByText('back')).toBeInTheDocument()
  unmount()

  answer.mockRejectedValueOnce(new ApiError({ status: 502, detail: 'HTTP 500 from the plugin' }))
  show(<PluginPanel ui={ui} reportId={7} />, 'USER')
  expect(await screen.findByText('Jira is not available')).toBeInTheDocument()
  expect(screen.queryByText('HTTP 500 from the plugin')).toBeNull()
})
