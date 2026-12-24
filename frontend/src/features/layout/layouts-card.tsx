import { Bot, MoreHorizontal, PanelsTopLeft, Pencil, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { Input } from '@/components/ui/input'
import { errorMessage } from '@/lib/api/errors'
import type { LayoutDto } from '@/lib/api/generated/model'
import { useLayout } from '@/lib/layout'
import { cn } from '@/lib/utils'
import { layoutText } from './labels'
import { LayoutPreview } from './layout-preview'
import { CUSTOMIZE_NS } from './namespaces'

/** Settings card: pick a layout like a theme, manage your own, or start customizing. */
export function LayoutsCard() {
  const { t } = useTranslation(CUSTOMIZE_NS)
  const { layouts, active, select, openCustomize, rename, remove } = useLayout()
  const [renaming, setRenaming] = useState<LayoutDto | null>(null)
  const [name, setName] = useState('')
  const [deleting, setDeleting] = useState<LayoutDto | null>(null)
  const failed = (e: unknown) => void toast.error(errorMessage(e, t('common:state.error')))

  return (
    <section className="rounded-xl border bg-card">
      <div className="p-5">
        <div className="flex flex-wrap items-start justify-between gap-x-4">
          <div className="min-w-0 flex-1 basis-60">
            <h2 className="font-medium">{t('layout:title')}</h2>
            <p className="mt-1 mb-4 text-[13px] text-muted-foreground">{t('layout:description')}</p>
          </div>
          <Button size="sm" variant="outline" className="mb-4" onClick={() => openCustomize('look')}><PanelsTopLeft />{t('layout:customize')}</Button>
        </div>
        <div role="radiogroup" aria-label={t('layout:title')} className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,13rem),1fr))] gap-4">
          {layouts.map((l) => {
            const selected = l.id === active.id
            const text = layoutText(t, l)
            return (
              <div key={l.id} className="relative">
                <button type="button" role="radio" aria-checked={selected} onClick={() => select(l.id).catch(failed)} className="group grid w-full gap-2 rounded-lg text-left outline-none focus-visible:ring-2 focus-visible:ring-ring">
                  <div className={cn('overflow-hidden rounded-lg border transition-shadow', selected ? 'ring-2 ring-foreground ring-offset-2 ring-offset-background' : 'group-hover:border-foreground/30')}>
                    <LayoutPreview spec={l.spec} />
                  </div>
                  <span className={cn(!l.builtIn && 'pr-8')}>
                    <span className="block truncate text-[13px] font-medium">{text.name}</span>
                    {text.description && <span className="line-clamp-2 text-xs text-muted-foreground">{text.description}</span>}
                    {l.agent && <span className="mt-0.5 flex items-center gap-1 text-xs text-muted-foreground"><Bot className="size-3 shrink-0" /><span className="truncate">{l.agent}</span></span>}
                  </span>
                </button>
                {!l.builtIn && (
                  <DropdownMenu>
                    <DropdownMenuTrigger asChild>
                      <Button variant="ghost" size="icon-sm" className="absolute top-25 right-0" aria-label={`${t('common:actions.more')}: ${text.name}`}><MoreHorizontal /></Button>
                    </DropdownMenuTrigger>
                    <DropdownMenuContent align="end">
                      <DropdownMenuItem onSelect={() => { setName(l.name); setRenaming(l) }}><Pencil />{t('layout:rename')}</DropdownMenuItem>
                      <DropdownMenuItem variant="destructive" onSelect={() => setDeleting(l)}><Trash2 />{t('common:actions.delete')}</DropdownMenuItem>
                    </DropdownMenuContent>
                  </DropdownMenu>
                )}
              </div>
            )
          })}
        </div>
        <p className="mt-5 flex gap-2 rounded-lg border bg-muted/30 p-3 text-[13px] text-muted-foreground">
          <Bot className="mt-0.5 size-4 shrink-0" />
          <span>{t('layout:agentHint')}</span>
        </p>
      </div>

      <Dialog open={!!renaming} onOpenChange={(o) => !o && setRenaming(null)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>{t('layout:rename')}</DialogTitle>
            <DialogDescription>{renaming?.name}</DialogDescription>
          </DialogHeader>
          <form
            id="rename-layout"
            onSubmit={(e) => {
              e.preventDefault()
              if (renaming && name.trim()) rename(renaming, name.trim()).then(() => setRenaming(null), failed)
            }}
          >
            <Input autoFocus maxLength={60} value={name} aria-label={t('layout:name')} onChange={(e) => setName(e.target.value)} />
          </form>
          <DialogFooter>
            <Button variant="outline" onClick={() => setRenaming(null)}>{t('common:actions.cancel')}</Button>
            <Button type="submit" form="rename-layout" disabled={!name.trim()}>{t('common:actions.save')}</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={t('layout:deleteTitle', { name: deleting?.name ?? '' })}
        description={t('layout:deleteDescription')}
        confirmLabel={t('common:actions.delete')}
        onConfirm={async () => {
          if (deleting) await remove(deleting.id)
        }}
      />
    </section>
  )
}
