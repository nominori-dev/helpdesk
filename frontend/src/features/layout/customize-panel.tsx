import { useMutation } from '@tanstack/react-query'
import { Loader2, PanelLeft, PanelRight, X } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { type ReactNode, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { NAV_ITEMS, navPages } from '@/components/nav'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { UnderlineTabs } from '@/components/underline-tabs'
import { errorMessage } from '@/lib/api/errors'
import { type CustomizeTab, useLayout } from '@/lib/layout'
import { ease } from '@/lib/motion'
import { Arrange, Choice } from './controls'
import { blockLabel, columnLabel, fieldLabel, layoutText, sectionLabel } from './labels'
import { CUSTOMIZE_NS } from './namespaces'

const NAME_MAX = 60
const CARD_FIELDS = ['ID', 'SEVERITY', 'STATUS', 'AGENT', 'PROJECT', 'RECEIVED'] as const

/**
 * Changes the layout while looking at it: every change shows on the page at once, and nothing is saved until the user
 * says so. Not modal, so other pages can be opened and arranged as well. Beside the page on large screens, in the
 * lower half on small ones.
 */
export function CustomizePanel({ isAdmin, pathname }: { isAdmin: boolean; pathname: string }) {
  const { customizing } = useLayout()
  return (
    <AnimatePresence>
      {customizing && (
        <motion.div
          key="customize"
          initial={{ opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, y: 12 }}
          transition={{ duration: 0.18, ease: ease.out }}
          className="fixed inset-x-0 bottom-0 z-40 h-[50dvh] border-t bg-background shadow-2xl lg:inset-y-0 lg:left-auto lg:h-auto lg:w-80 lg:border-t-0 lg:border-l lg:shadow-none"
        >
          <Panel tab={customizing} isAdmin={isAdmin} pathname={pathname} />
        </motion.div>
      )}
    </AnimatePresence>
  )
}

function Panel({ tab, isAdmin, pathname }: { tab: CustomizeTab; isAdmin: boolean; pathname: string }) {
  const { t } = useTranslation(CUSTOMIZE_NS)
  const { layouts, active, dirty, discard, restore, openCustomize, closeCustomize, select } = useLayout()
  const heading = useRef<HTMLHeadingElement>(null)
  useEffect(() => heading.current?.focus(), [])

  /** Dropping changes is easy to do by accident, so it can be undone. */
  const drop = () => {
    const draft = discard()
    if (!draft) return
    toast(t('layout:discarded'), {
      action: { label: t('layout:undo'), onClick: () => { restore(draft); openCustomize(tab) } },
    })
  }
  const close = () => {
    drop()
    closeCustomize()
  }

  return (
    <section
      role="dialog"
      aria-label={t('layout:customize')}
      className="flex h-full flex-col"
      onKeyDown={(e) => { if (e.key === 'Escape' && !e.defaultPrevented) close() }}
    >
      <header className="flex items-center gap-2 px-4 pt-3 pb-2">
        <h2 ref={heading} tabIndex={-1} className="flex-1 text-sm font-medium outline-none">{t('layout:customize')}</h2>
        <Button variant="ghost" size="icon-sm" aria-label={t('common:actions.close')} onClick={close}><X /></Button>
      </header>
      <div className="px-4 pb-1">
        <Select
          value={active.id}
          onValueChange={(id) => {
            drop()
            select(id).catch((e) => toast.error(errorMessage(e, t('common:state.error'))))
          }}
        >
          <SelectTrigger size="sm" className="w-full" aria-label={t('layout:title')}><SelectValue /></SelectTrigger>
          <SelectContent>{layouts.map((l) => <SelectItem key={l.id} value={l.id}>{layoutText(t, l).name}</SelectItem>)}</SelectContent>
        </Select>
      </div>
      <UnderlineTabs
        value={tab}
        onChange={openCustomize}
        tabs={[{ value: 'page', label: t('layout:tab.page') }, { value: 'nav', label: t('layout:tab.nav') }, { value: 'look', label: t('layout:tab.look') }]}
        className="mb-0 px-2"
      />
      <div className="grid min-h-0 flex-1 content-start gap-5 overflow-y-auto p-4">
        {tab === 'page' ? <PageOptions pathname={pathname} /> : tab === 'nav' ? <NavOptions isAdmin={isAdmin} /> : <LookOptions />}
      </div>
      {dirty && <SaveBar key={active.id} onDiscard={drop} />}
    </section>
  )
}

function SaveBar({ onDiscard }: { onDiscard: () => void }) {
  const { t } = useTranslation(CUSTOMIZE_NS)
  const { active, save, saveAs } = useLayout()
  const [naming, setNaming] = useState(active.builtIn)
  const [name, setName] = useState('')
  const store = useMutation({
    mutationFn: () => (naming ? saveAs(name.trim()) : save()),
    onSuccess: () => toast.success(t('layout:saved')),
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })
  return (
    <form
      className="grid gap-2 border-t bg-muted/30 p-3"
      onSubmit={(e) => { e.preventDefault(); if (!naming || name.trim()) store.mutate() }}
    >
      {naming && <Input className="h-8" maxLength={NAME_MAX} value={name} placeholder={t('layout:namePlaceholder')} aria-label={t('layout:name')} onChange={(e) => setName(e.target.value)} />}
      <div className="flex flex-wrap items-center justify-end gap-2">
        <Button type="button" variant="ghost" size="sm" disabled={store.isPending} onClick={onDiscard}>{t('layout:discard')}</Button>
        {!active.builtIn && !naming && <Button type="button" variant="outline" size="sm" onClick={() => setNaming(true)}>{t('layout:saveAsNew')}</Button>}
        <Button type="submit" size="sm" disabled={store.isPending || (naming && !name.trim())}>
          {store.isPending && <Loader2 className="animate-spin" />}
          {naming ? t('layout:saveNew') : t('common:actions.save')}
        </Button>
      </div>
    </form>
  )
}

function LookOptions() {
  const { t } = useTranslation(CUSTOMIZE_NS)
  const { spec: { shell }, change } = useLayout()
  return (
    <>
      <Choice label={t('layout:look.width')} hint={t('layout:look.widthHint')} value={shell.width} onChange={(width) => change({ shell: { width } })} options={(['NORMAL', 'WIDE', 'FULL'] as const).map((v) => ({ value: v, label: t(`layout:look.widths.${v}`) }))} />
      <Choice label={t('layout:look.density')} value={shell.density} onChange={(density) => change({ shell: { density } })} options={(['COMPACT', 'COMFORTABLE', 'SPACIOUS'] as const).map((v) => ({ value: v, label: t(`layout:look.densities.${v}`) }))} />
      <Choice label={t('layout:look.corners')} value={shell.corners} onChange={(corners) => change({ shell: { corners } })} options={(['SHARP', 'ROUNDED', 'SOFT'] as const).map((v) => ({ value: v, label: t(`layout:look.cornerStyles.${v}`) }))} />
    </>
  )
}

function NavOptions({ isAdmin }: { isAdmin: boolean }) {
  const { t } = useTranslation(CUSTOMIZE_NS)
  const { spec, change } = useLayout()
  const { shell, pages } = spec
  const { visible, hidden } = navPages(pages, isAdmin)
  const mine = pages.order.flatMap((p) => [...visible, ...hidden].find((i) => i.page === p) ?? [])
  return (
    <>
      <Choice label={t('layout:nav.position')} hint={t('layout:nav.positionHint')} value={shell.nav} onChange={(nav) => change({ shell: { nav } })} options={(['TOP', 'SIDE', 'RAIL'] as const).map((v) => ({ value: v, label: t(`layout:nav.positions.${v}`) }))} />
      {shell.nav !== 'RAIL' && (
        <Choice label={t('layout:nav.labels')} value={shell.navLabels} onChange={(navLabels) => change({ shell: { navLabels } })} options={(['TEXT', 'ICON_TEXT'] as const).map((v) => ({ value: v, label: t(`layout:nav.labelStyles.${v}`) }))} />
      )}
      <Arrange
        label={t('layout:nav.pages')}
        hint={t('layout:nav.pagesHint')}
        items={mine.map((i) => ({ id: i.page, label: t(`common:${i.labelKey}`) }))}
        hidden={pages.hidden}
        // pages this user cannot open keep their place at the end
        onOrder={(order) => change({ pages: { order: [...order, ...pages.order.filter((p) => !order.includes(p))] } })}
        onHidden={(next) => change({ pages: { hidden: next } })}
      />
      <div className="grid gap-1.5">
        <p className="text-[13px] font-medium">{t('layout:nav.startPage')}</p>
        <Select value={mine.some((i) => i.page === shell.startPage) ? shell.startPage : 'REPORTS'} onValueChange={(v) => change({ shell: { startPage: v as typeof shell.startPage } })}>
          <SelectTrigger size="sm" className="w-full" aria-label={t('layout:nav.startPage')}><SelectValue /></SelectTrigger>
          <SelectContent>{mine.map((i) => <SelectItem key={i.page} value={i.page}>{t(`common:${i.labelKey}`)}</SelectItem>)}</SelectContent>
        </Select>
      </div>
    </>
  )
}

/** The options of the page that is open. */
function PageOptions({ pathname }: { pathname: string }) {
  const { t } = useTranslation(CUSTOMIZE_NS)
  const { spec, change } = useLayout()
  const [, section, id] = pathname.split('/')
  const collection = (['GRID', 'LIST'] as const).map((v) => ({ value: v, label: t(`layout:collections.${v}`) }))
  const page = NAV_ITEMS.find((i) => i.to === `/${section}`)

  let options: ReactNode = null
  if (section === 'reports' && id) {
    const r = spec.report
    options = (
      <>
        <Choice label={t('layout:report.sidebar')} value={r.sidebarPosition} onChange={(sidebarPosition) => change({ report: { sidebarPosition } })} options={(['LEFT', 'RIGHT', 'BELOW'] as const).map((v) => ({ value: v, label: t(`layout:report.positions.${v}`) }))} />
        <Arrange
          label={t('layout:report.blocks')}
          hint={t('layout:report.blocksHint')}
          items={r.order.map((b) => ({ id: b, label: blockLabel(t, b) }))}
          hidden={r.hidden}
          onOrder={(order) => change({ report: { order } })}
          onHidden={(hidden) => change({ report: { hidden } })}
          extra={(b) => {
            const aside = r.sidebar.includes(b)
            const Icon = r.sidebarPosition === 'LEFT' ? PanelLeft : PanelRight
            return (
              <button
                type="button"
                role="switch"
                aria-checked={aside}
                aria-label={t('layout:report.inSidebar', { item: blockLabel(t, b) })}
                title={aside ? t('layout:report.toMain') : t('layout:report.toSidebar')}
                onClick={() => change({ report: { sidebar: aside ? r.sidebar.filter((x) => x !== b) : [...r.sidebar, b] } })}
                className="grid size-7 shrink-0 place-items-center rounded text-muted-foreground/40 outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring aria-checked:text-foreground"
              >
                <Icon className="size-3.5" />
              </button>
            )
          }}
        />
      </>
    )
  } else if (section === 'reports') {
    const r = spec.reports
    options = (
      <>
        <Choice label={t('layout:view')} hint={t('layout:reports.viewHint')} value={r.view} onChange={(view) => change({ reports: { view } })} options={(['TABLE', 'CARDS'] as const).map((v) => ({ value: v, label: t(`layout:reports.views.${v}`) }))} />
        <Choice label={t('layout:reports.filters')} hint={t('layout:reports.filtersHint')} value={r.filters} onChange={(filters) => change({ reports: { filters } })} options={(['TOP', 'SIDE'] as const).map((v) => ({ value: v, label: t(`layout:reports.filterPositions.${v}`) }))} />
        <Arrange
          label={t('layout:reports.columns')}
          items={r.order.map((c) => ({ id: c, label: columnLabel(t, c), fixed: c === 'TITLE' }))}
          hidden={r.hidden}
          onOrder={(order) => change({ reports: { order } })}
          onHidden={(hidden) => change({ reports: { hidden } })}
        />
      </>
    )
  } else if (section === 'board') {
    const b = spec.board
    options = (
      <>
        <Choice label={t('layout:view')} value={b.view} onChange={(view) => change({ board: { view } })} options={(['COLUMNS', 'ROWS'] as const).map((v) => ({ value: v, label: t(`layout:board.views.${v}`) }))} />
        <Arrange
          label={t('layout:board.statuses')}
          hint={t('layout:board.statusesHint')}
          items={b.order.map((s) => ({ id: s, label: t(`common:workflowStatus.${s}`) }))}
          hidden={b.hidden}
          onOrder={(order) => change({ board: { order } })}
          onHidden={(hidden) => change({ board: { hidden } })}
        />
        <Arrange
          label={t('layout:board.fields')}
          items={[{ id: 'TITLE' as const, label: columnLabel(t, 'TITLE'), fixed: true }, ...CARD_FIELDS.map((f) => ({ id: f, label: fieldLabel(t, f) }))]}
          hidden={b.hiddenFields}
          onHidden={(next) => change({ board: { hiddenFields: next.filter((f) => f !== 'TITLE') } })}
        />
      </>
    )
  } else if (section === 'telemetry' && id) {
    options = <Choice label={t('layout:telemetry.charts')} value={spec.telemetry.charts} onChange={(charts) => change({ telemetry: { charts } })} options={(['SMALL', 'MEDIUM', 'LARGE'] as const).map((v) => ({ value: v, label: t(`layout:telemetry.sizes.${v}`) }))} />
  } else if (section === 'telemetry') {
    options = <Choice label={t('layout:view')} value={spec.telemetry.view} onChange={(view) => change({ telemetry: { view } })} options={collection} />
  } else if (section === 'projects' && !id) {
    options = <Choice label={t('layout:view')} value={spec.projects.view} onChange={(view) => change({ projects: { view } })} options={collection} />
  } else if (section === 'settings') {
    const s = spec.settings
    options = (
      <Arrange
        label={t('layout:settings.sections')}
        items={s.order.map((x) => ({ id: x, label: sectionLabel(t, x) }))}
        hidden={s.hidden}
        onOrder={(order) => change({ settings: { order } })}
        onHidden={(hidden) => change({ settings: { hidden } })}
      />
    )
  }

  return (
    <>
      {page && <p className="text-xs text-muted-foreground">{t('layout:pageHint', { page: t(`common:${page.labelKey}`) })}</p>}
      {options ?? <p className="rounded-lg border border-dashed p-4 text-center text-[13px] text-muted-foreground">{t('layout:noPageOptions')}</p>}
    </>
  )
}
