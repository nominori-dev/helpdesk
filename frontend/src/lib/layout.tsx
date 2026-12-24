import { queryOptions, useQuery, useQueryClient } from '@tanstack/react-query'
import { createContext, type ReactNode, useCallback, useContext, useEffect, useLayoutEffect, useMemo, useState } from 'react'
import { getLayoutListQueryKey, layoutCreate, layoutDelete, layoutList, layoutSelect, layoutUpdate } from '@/lib/api/generated/layout/layout'
import type { LayoutDto, LayoutsDto, LayoutSpec } from '@/lib/api/generated/model'

/**
 * UI layouts (ADR-0012). A layout is data: choices from closed lists that the backend validates. Components read the
 * layout in use with `useLayoutSpec()` and pick one of their own responsive arrangements; nothing in a layout is ever
 * used as a class name, style, markup or URL.
 */
export const DEFAULT_LAYOUT = 'DEFAULT'

/** Polled while the page is visible, so a layout an agent saves or applies shows up without a reload. */
export const layoutsQuery = queryOptions({
  queryKey: getLayoutListQueryKey(),
  queryFn: () => layoutList(),
  staleTime: 5_000,
  refetchInterval: 15_000,
})

export type CustomizeTab = 'page' | 'nav' | 'look'
/** New values for some fields of some sections. */
export type LayoutPatch = { [S in keyof LayoutSpec]?: Partial<LayoutSpec[S]> }

export function patchSpec(spec: LayoutSpec, patch: LayoutPatch): LayoutSpec {
  const next = { ...spec } as Record<string, object>
  for (const [section, fields] of Object.entries(patch)) next[section] = { ...next[section], ...fields }
  return next as unknown as LayoutSpec
}

export const activeLayout = (data: LayoutsDto): LayoutDto => data.layouts.find((l) => l.id === data.active) ?? data.layouts[0]!

interface LayoutState {
  layouts: LayoutDto[]
  /** The layout in use, as saved. */
  active: LayoutDto
  /** What the UI renders: the unsaved draft while customizing, else the layout in use. */
  spec: LayoutSpec
  dirty: boolean
  change: (patch: LayoutPatch) => void
  /** Drops the draft and returns it, so that it can be brought back with [restore]. */
  discard: () => LayoutSpec | null
  restore: (draft: LayoutSpec) => void
  /** The open tab of the customize panel, or null while it is closed. */
  customizing: CustomizeTab | null
  openCustomize: (tab?: CustomizeTab) => void
  closeCustomize: () => void
  select: (id: string) => Promise<void>
  /** Saves the draft to the layout in use, which must be one of the user's own. */
  save: () => Promise<void>
  /** Saves what is shown as a new layout and switches to it. */
  saveAs: (name: string) => Promise<void>
  rename: (layout: LayoutDto, name: string) => Promise<void>
  remove: (id: string) => Promise<void>
}

const LayoutContext = createContext<LayoutState | null>(null)

/** Needs `layoutsQuery` to be loaded (see routes/_app.tsx), so the first render already has the right layout. */
export function LayoutProvider({ initial, children }: { initial: LayoutsDto; children: ReactNode }) {
  const queryClient = useQueryClient()
  const data = useQuery(layoutsQuery).data ?? initial
  const active = activeLayout(data)
  const [draft, setDraft] = useState<LayoutSpec | null>(null)
  const [customizing, setCustomizing] = useState<CustomizeTab | null>(null)
  const spec = draft ?? active.spec

  // Spacing and radius are design tokens (globals.css); the attributes only pick one of the predefined sets.
  const { density, corners } = spec.shell
  useLayoutEffect(() => {
    const root = document.documentElement
    root.dataset.density = density.toLowerCase()
    root.dataset.corners = corners.toLowerCase()
  }, [density, corners])
  useEffect(() => () => {
    delete document.documentElement.dataset.density
    delete document.documentElement.dataset.corners
  }, [])

  const update = useCallback(async (fn: (old: LayoutsDto) => LayoutsDto) => {
    await queryClient.cancelQueries({ queryKey: layoutsQuery.queryKey })
    queryClient.setQueryData(layoutsQuery.queryKey, (old) => (old ? fn(old) : old))
  }, [queryClient])

  const change = useCallback((patch: LayoutPatch) => setDraft((d) => patchSpec(d ?? active.spec, patch)), [active.spec])
  const discard = useCallback(() => {
    setDraft(null)
    return draft
  }, [draft])
  const openCustomize = useCallback((tab: CustomizeTab = 'page') => setCustomizing(tab), [])
  const closeCustomize = useCallback(() => setCustomizing(null), [])

  const select = useCallback(async (id: string) => {
    setDraft(null)
    await update((old) => ({ ...old, active: id }))
    try {
      queryClient.setQueryData(layoutsQuery.queryKey, await layoutSelect({ id }))
    } catch (e) {
      void queryClient.invalidateQueries({ queryKey: layoutsQuery.queryKey })
      throw e
    }
  }, [queryClient, update])

  const store = useCallback(async (layout: LayoutDto, name: string, next: LayoutSpec) => {
    const saved = await layoutUpdate(layout.id, { name, description: layout.description, spec: next })
    await update((old) => ({ ...old, layouts: old.layouts.map((l) => (l.id === saved.id ? saved : l)) }))
  }, [update])

  const save = useCallback(async () => {
    await store(active, active.name, spec)
    setDraft(null)
  }, [store, active, spec])

  const saveAs = useCallback(async (name: string) => {
    const saved = await layoutCreate({ name, spec })
    await update((old) => ({ ...old, layouts: [...old.layouts, saved] }))
    await select(saved.id)
  }, [spec, update, select])

  const rename = useCallback((layout: LayoutDto, name: string) => store(layout, name, layout.spec), [store])
  const remove = useCallback(async (id: string) => {
    const left = await layoutDelete(id)
    if (id === active.id) setDraft(null)
    await update(() => left)
  }, [active.id, update])

  const value = useMemo<LayoutState>(() => ({
    layouts: data.layouts, active, spec, dirty: draft !== null, change, discard, restore: setDraft,
    customizing, openCustomize, closeCustomize, select, save, saveAs, rename, remove,
  }), [data.layouts, active, spec, draft, change, discard, customizing, openCustomize, closeCustomize, select, save, saveAs, rename, remove])
  return <LayoutContext.Provider value={value}>{children}</LayoutContext.Provider>
}

export function useLayout(): LayoutState {
  const ctx = useContext(LayoutContext)
  if (!ctx) throw new Error('useLayout must be used inside LayoutProvider')
  return ctx
}

export const useLayoutSpec = () => useLayout().spec

/** The items of an arrangement that are shown, in order. */
export const shown = <T extends string>(a: { order: T[]; hidden: T[] }): T[] => a.order.filter((x) => !a.hidden.includes(x))
