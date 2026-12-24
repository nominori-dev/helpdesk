import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { NAV_ITEMS, navPages, startPath } from '@/components/nav'
import { gridColumns, narrowColumns, wideOnly } from '@/features/reports/columns'
import type { LayoutDto, LayoutsDto } from '@/lib/api/generated/model'
import { DEFAULT_SPEC, layoutDto } from '@/test/layouts'
import { LayoutProvider, layoutsQuery, patchSpec, shown, useLayout } from './layout'

const api = vi.hoisted(() => ({ list: vi.fn(), select: vi.fn(), create: vi.fn(), update: vi.fn(), remove: vi.fn() }))
vi.mock('@/lib/api/generated/layout/layout', () => ({
  getLayoutListQueryKey: () => ['/internal/api/layouts'],
  layoutList: api.list, layoutSelect: api.select, layoutCreate: api.create, layoutUpdate: api.update, layoutDelete: api.remove,
}))

describe('navigation', () => {
  it('sorts and hides pages but never drops one', () => {
    const { visible, hidden } = navPages({ order: ['BOARD', 'SETTINGS'], hidden: ['REPORTS', 'USERS'] }, true)
    expect(visible.map((i) => i.page).slice(0, 2)).toEqual(['BOARD', 'SETTINGS'])
    expect(hidden.map((i) => i.page)).toEqual(['REPORTS', 'USERS'])
    expect(visible.length + hidden.length).toBe(NAV_ITEMS.length)
  })

  it('never shows admin pages to a user, whatever the layout says', () => {
    const { visible, hidden } = navPages({ order: ['USERS', 'PROJECTS', 'REPORTS'], hidden: ['CONNECTIONS'] }, false)
    expect([...visible, ...hidden].some((i) => i.adminOnly)).toBe(false)
  })

  it('starts on the chosen page if the user can open it', () => {
    const spec = patchSpec(DEFAULT_SPEC, { shell: { startPage: 'USERS' } })
    expect(startPath(spec, true)).toBe('/users')
    expect(startPath(spec, false)).toBe('/reports')
  })
})

describe('reports columns', () => {
  it('keeps the narrow table of the default layout: no project and workflow', () => {
    const columns = shown(DEFAULT_SPEC.reports)
    expect(narrowColumns(columns)).toEqual(['ID', 'TITLE', 'SEVERITY', 'STATUS', 'RECEIVED'])
    expect(wideOnly('PROJECT', columns)).toContain('hidden')
    expect(gridColumns(columns)).toMatchObject({ '--narrow': '3.5rem minmax(0,1fr) 6.5rem 7.5rem 7rem' })
  })

  it('uses the room of hidden columns for others, in the order of the layout', () => {
    expect(narrowColumns(shown({ order: ['WORKFLOW', 'TITLE', 'ID', 'PROJECT', 'SEVERITY', 'STATUS', 'RECEIVED'], hidden: ['ID', 'STATUS'] })))
      .toEqual(['WORKFLOW', 'TITLE', 'PROJECT', 'SEVERITY', 'RECEIVED'])
  })
})

describe('LayoutProvider', () => {
  let client: QueryClient
  const mine: LayoutDto = layoutDto('custom-1', { name: 'Mine', builtIn: false })
  const data: LayoutsDto = { active: 'DEFAULT', layouts: [layoutDto('DEFAULT'), mine] }
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}><LayoutProvider initial={data}>{children}</LayoutProvider></QueryClientProvider>
  )

  beforeEach(() => {
    client = new QueryClient()
    client.setQueryData(layoutsQuery.queryKey, data)
    Object.values(api).forEach((f) => f.mockReset())
    api.list.mockResolvedValue(data)
  })

  it('previews changes without saving, and can bring discarded ones back', () => {
    const { result } = renderHook(useLayout, { wrapper })
    act(() => result.current.change({ shell: { nav: 'SIDE', density: 'COMPACT' } }))
    act(() => result.current.change({ board: { view: 'ROWS' } }))
    expect(result.current.spec.shell.nav).toBe('SIDE')
    expect(result.current.spec.board.view).toBe('ROWS')
    expect(document.documentElement.dataset.density).toBe('compact')
    expect(api.update).not.toHaveBeenCalled()

    let draft: ReturnType<typeof result.current.discard> = null
    act(() => { draft = result.current.discard() })
    expect(result.current.spec).toEqual(DEFAULT_SPEC)
    act(() => result.current.restore(draft!))
    expect(result.current.spec.shell.nav).toBe('SIDE')
  })

  it('saves changes to a built-in layout as a new one and switches to it', async () => {
    const { result } = renderHook(useLayout, { wrapper })
    act(() => result.current.change({ shell: { width: 'FULL' } }))
    const saved = layoutDto('custom-2', { name: 'Wide', builtIn: false, spec: result.current.spec })
    api.create.mockResolvedValue(saved)
    api.select.mockResolvedValue({ active: saved.id, layouts: [...data.layouts, saved] })
    await act(() => result.current.saveAs('Wide'))
    expect(api.create).toHaveBeenCalledWith({ name: 'Wide', spec: patchSpec(DEFAULT_SPEC, { shell: { width: 'FULL' } }) })
    await waitFor(() => expect(result.current.active.id).toBe('custom-2'))
    expect(result.current.dirty).toBe(false)
  })

  it('goes back when switching fails', async () => {
    const { result } = renderHook(useLayout, { wrapper })
    api.select.mockRejectedValue(new Error('offline'))
    await act(async () => { await expect(result.current.select('custom-1')).rejects.toThrow('offline') })
    await waitFor(() => expect(result.current.active.id).toBe('DEFAULT'))
  })
})
