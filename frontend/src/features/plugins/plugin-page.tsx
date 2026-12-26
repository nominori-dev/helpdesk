import { Link } from '@tanstack/react-router'
import { SearchX } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/empty-state'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { usePluginUiList } from '@/lib/api/generated/plugin-ui/plugin-ui'
import { PluginContent } from './plugin-panel'

/** A page a plugin adds. */
export function PluginPage({ plugin, page }: { plugin: string; page: string }) {
  const { t } = useTranslation(['plugins', 'common'])
  const list = usePluginUiList({ query: { staleTime: 60_000 } })
  const ui = list.data?.find((u) => u.plugin === plugin && u.key === page && u.slot === 'page')
  if (ui) {
    return (
      <>
        <PageHeader title={ui.title} description={t('plugins:view.from', { plugin: ui.pluginName })} />
        <PluginContent ui={ui} />
      </>
    )
  }
  if (list.isPending) return <Skeleton className="h-48 rounded-xl" />
  return (
    <EmptyState
      icon={SearchX} title={list.isError ? t('common:state.error') : t('plugins:view.notFound')}
      action={<Button size="sm" variant="outline" asChild><Link to="/reports">{t('common:actions.back')}</Link></Button>}
    />
  )
}
