import type { QueryClient } from '@tanstack/react-query'
import type { PluginUiDto, PluginUiDtoSlot } from '@/lib/api/generated/model'
import { getPluginUiListQueryKey, usePluginUiList } from '@/lib/api/generated/plugin-ui/plugin-ui'

/** What plugins add to [slot]; for places in a project only plugins that may work in it. */
export function usePluginUi(slot: PluginUiDtoSlot, projectId?: number): PluginUiDto[] {
  const list = usePluginUiList({ query: { staleTime: 60_000 } }).data ?? []
  return list.filter((ui) => ui.slot === slot && (projectId === undefined || !ui.projectIds || ui.projectIds.includes(projectId)))
}

export const invalidatePluginUi = (qc: QueryClient) => qc.invalidateQueries({ queryKey: getPluginUiListQueryKey() })
