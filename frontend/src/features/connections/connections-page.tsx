import { Plug, Plus, SearchX } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/empty-state'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { useConnectionList, useConnectionTypes } from '@/lib/api/generated/connection/connection'
import type { ConnectionDto, ConnectionTypeDto } from '@/lib/api/generated/model'
import { listItem, spring } from '@/lib/motion'
import { ConnectionSheet } from './connection-sheet'
import { TYPE_ICON } from './type-icon'

export function ConnectionsPage() {
  const { t } = useTranslation(['connections', 'common'])
  const connections = useConnectionList()
  const types = useConnectionTypes()
  const [sheet, setSheet] = useState<{ open: boolean; connection: ConnectionDto | null; type?: ConnectionTypeDto['type'] }>({ open: false, connection: null })

  const list = connections.data ?? []
  const typeList = types.data ?? []
  const openNew = (type?: ConnectionTypeDto['type']) => setSheet({ open: true, connection: null, type })

  return (
    <>
      <PageHeader
        title={t('connections:title')}
        description={t('connections:description')}
        actions={
          <Button size="sm" disabled={!typeList.length} onClick={() => openNew()}>
            <Plus />
            {t('connections:create')}
          </Button>
        }
      />
      {connections.isError ? (
        <EmptyState icon={SearchX} title={t('common:state.error')} description={t('common:state.errorDescription')} action={<Button size="sm" variant="outline" onClick={() => void connections.refetch()}>{t('common:actions.retry')}</Button>} />
      ) : !connections.data || !types.data ? (
        <div className="grid gap-3">{Array.from({ length: 3 }, (_, i) => <Skeleton key={i} className="h-16 rounded-xl" />)}</div>
      ) : list.length === 0 ? (
        <EmptyState icon={Plug} title={t('connections:emptyTitle')} description={t('connections:emptyDescription')} action={<Button size="sm" variant="outline" onClick={() => openNew()}><Plus />{t('connections:create')}</Button>} />
      ) : (
        <div className="grid gap-8">
          {typeList.map((type) => {
            const items = list.filter((c) => c.type === type.type).sort((a, b) => a.name.localeCompare(b.name))
            return (
              <section key={type.type}>
                <div className="mb-2 flex items-center justify-between">
                  <h2 className="flex items-center gap-2 text-[13px] font-medium">
                    {TYPE_ICON[type.type]}
                    {t(`common:connectionType.${type.type}`)}
                    <span className="text-muted-foreground tabular-nums">{items.length}</span>
                  </h2>
                  <Button variant="ghost" size="xs" onClick={() => openNew(type.type)}>
                    <Plus />
                    {t('connections:add')}
                  </Button>
                </div>
                {items.length === 0 ? (
                  <p className="rounded-xl border border-dashed px-4 py-5 text-center text-[13px] text-muted-foreground">{t('connections:noneOfType')}</p>
                ) : (
                  <motion.ul layout className="divide-y overflow-hidden rounded-xl border bg-card">
                    <AnimatePresence initial={false}>
                      {items.map((c) => (
                        <motion.li key={c.id} layout {...listItem} exit={{ opacity: 0, height: 0 }} transition={spring.layout}>
                          <button type="button" onClick={() => setSheet({ open: true, connection: c })} className="flex w-full items-center gap-3 px-4 py-3 text-left transition-colors hover:bg-muted/40">
                            <span className="grid size-8 shrink-0 place-items-center rounded-full border bg-muted/50">{TYPE_ICON[c.type]}</span>
                            <div className="min-w-0 flex-1">
                              <p className="truncate text-sm font-medium">{c.name}</p>
                              <p className="truncate text-xs text-muted-foreground">{c.summary}{c.description ? ` · ${c.description}` : ''}</p>
                            </div>
                          </button>
                        </motion.li>
                      ))}
                    </AnimatePresence>
                  </motion.ul>
                )}
              </section>
            )
          })}
        </div>
      )}
      <ConnectionSheet
        open={sheet.open}
        onOpenChange={(open) => setSheet((s) => ({ ...s, open }))}
        connection={sheet.connection}
        initialType={sheet.type}
        types={typeList}
      />
    </>
  )
}
