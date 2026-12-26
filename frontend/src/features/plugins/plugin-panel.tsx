import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { RotateCw } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Section } from '@/components/section'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { ApiError } from '@/lib/api/http'
import { invalidateReports } from '@/lib/api/invalidate'
import type { PluginToastDto, PluginUiDto } from '@/lib/api/generated/model'
import { pluginUiRender } from '@/lib/api/generated/plugin-ui/plugin-ui'
import { useMe } from '@/lib/session'
import { PluginView } from './components'
import type { UiNode } from './ui-nodes.gen'

const TOAST = { SUCCESS: toast.success, INFO: toast.info, DANGER: toast.error }
const showToast = (message?: PluginToastDto | null) => message && TOAST[message.tone](message.message)

interface Place { ui: PluginUiDto; reportId?: number; projectId?: number }

/** One view of a plugin: loads it, runs its actions and shows the view the plugin answers with. */
export function PluginContent({ ui, reportId, projectId }: Place) {
  const { t, i18n } = useTranslation(['plugins', 'common'])
  const queryClient = useQueryClient()
  const isAdmin = useMe().data?.role === 'ADMIN'
  const context = { reportId, projectId, language: i18n.language }
  const queryKey = ['plugin-view', ui.plugin, ui.key, context]
  const view = useQuery({
    queryKey,
    queryFn: async () => {
      const answer = await pluginUiRender(ui.plugin, ui.key, context)
      showToast(answer.toast)
      return answer
    },
    // Only loaded when opened: a refetch in the background would throw away what the user typed.
    staleTime: Infinity, gcTime: 0, retry: false, refetchOnReconnect: false,
  })
  const explain = (e: unknown) => (isAdmin && e instanceof ApiError && e.problem.detail) || t('common:state.errorDescription')

  const action = useMutation({
    mutationFn: ({ name, values }: { name: string; values: Record<string, string>; source: UiNode }) =>
      pluginUiRender(ui.plugin, ui.key, { ...context, action: name, values }),
    onSuccess: (answer) => {
      queryClient.setQueryData(queryKey, answer)
      showToast(answer.toast)
      // the plugin may have changed the report through the plugin API
      void invalidateReports(queryClient)
    },
    onError: (e) => toast.error(t('plugins:view.failed', { plugin: ui.pluginName }), { description: explain(e) }),
  })

  if (view.isError) {
    return (
      <div className="grid justify-items-start gap-3 text-[13px]" role="alert">
        <div>
          <p className="font-medium">{t('plugins:view.failed', { plugin: ui.pluginName })}</p>
          <p className="mt-0.5 text-muted-foreground [overflow-wrap:anywhere]">{explain(view.error)}</p>
        </div>
        <Button size="sm" variant="outline" disabled={view.isFetching} onClick={() => void view.refetch()}><RotateCw />{t('common:actions.retry')}</Button>
      </div>
    )
  }
  if (!view.data) return <div className="grid gap-3" aria-busy>{Array.from({ length: 3 }, (_, i) => <Skeleton key={i} className="h-4" />)}</div>
  return (
    // a new view starts with fresh forms
    <PluginView
      key={view.dataUpdatedAt}
      view={view.data.view as unknown as UiNode}
      actions={{ run: (name, values, source) => action.mutate({ name, values, source }), pending: action.isPending ? action.variables.source : null }}
    />
  )
}

/** A plugin's block on a page. The title row always says which plugin it comes from. */
export function PluginPanel(place: Place) {
  return <Section title={place.ui.title} hint={place.ui.pluginName}><PluginContent {...place} /></Section>
}
