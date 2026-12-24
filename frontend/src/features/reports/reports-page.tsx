import { keepPreviousData } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { ArrowUp, Inbox, Plus, SearchX, X } from 'lucide-react'
import { AnimatePresence, LayoutGroup, motion } from 'motion/react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/empty-state'
import { PageHeader } from '@/components/page-header'
import { ReportStatusBadge, SeverityBadge, WorkflowLabel } from '@/components/status'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'
import { useProjectList } from '@/lib/api/generated/project/project'
import { useReportList } from '@/lib/api/generated/report/report'
import type { ReportRow } from '@/lib/api/generated/model'
import { formatDateTime, formatRelative } from '@/lib/format'
import { shown, useLayoutSpec } from '@/lib/layout'
import { listItem, spring } from '@/lib/motion'
import { PHONE, useMedia } from '@/lib/use-media'
import { cn } from '@/lib/utils'
import { COLUMN_KEY } from '@/features/layout/labels'
import { GRID, gridColumns, type ReportColumn, wideOnly } from './columns'
import { useNewIssue } from './new-issue'
import {
  PAGE_SIZE,
  REPORT_STATUSES,
  type ReportsSearch,
  SEVERITIES,
  type SortField,
  WORKFLOW_STATUSES,
} from './search'

const ANY = '__any'
/** Sort fields and texts of the columns a layout arranges. */
const SORT_FIELD = {
  ID: 'id', TITLE: 'title', PROJECT: 'project', SEVERITY: 'severity', STATUS: 'status', WORKFLOW: 'workflowStatus', RECEIVED: 'receivedAt',
} as const satisfies Record<ReportColumn, SortField>

export function ReportsPage({ search }: { search: ReportsSearch }) {
  const openNewIssue = useNewIssue()
  const { t, i18n } = useTranslation(['reports', 'common', 'layout'])
  const navigate = useNavigate({ from: '/reports/' })
  const setSearch = (patch: Partial<ReportsSearch>, resetPage = true) =>
    void navigate({ search: (prev) => ({ ...prev, ...patch, ...(resetPage ? { page: undefined } : {}) }), replace: true })

  const layout = useLayoutSpec().reports
  const columns = shown(layout)
  const cards = useMedia(PHONE) || layout.view === 'CARDS'
  const side = layout.filters === 'SIDE'

  const page = search.page ?? 0
  const sort = search.sort ?? 'receivedAt'
  const dir = search.dir ?? (search.sort ? 'asc' : 'desc')

  const reports = useReportList(
    {
      q: search.q,
      projectId: search.projectId,
      status: search.status,
      workflowStatus: search.workflowStatus,
      severity: search.severity,
      page,
      size: PAGE_SIZE,
      sort: [`${sort},${dir}`],
    },
    { query: { placeholderData: keepPreviousData } },
  )
  const projects = useProjectList()
  const [hovered, setHovered] = useState<number | null>(null)

  // Debounced search box, written to the URL.
  const [q, setQ] = useState(search.q ?? '')
  useEffect(() => setQ(search.q ?? ''), [search.q])
  useEffect(() => {
    if ((search.q ?? '') === q.trim()) return
    const id = window.setTimeout(() => setSearch({ q: q.trim() || undefined }), 250)
    return () => window.clearTimeout(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [q])

  const filtered = !!(search.q || search.projectId || search.status || search.workflowStatus || search.severity)
  const data = reports.data
  const total = data?.total ?? 0
  const from = total === 0 ? 0 : page * PAGE_SIZE + 1
  const to = Math.min(total, (page + 1) * PAGE_SIZE)

  const toggleSort = (field: SortField) =>
    setSearch({ sort: field, dir: sort === field && dir === 'asc' ? 'desc' : 'asc' }, false)

  const header = (column: ReportColumn, className?: string) => {
    const field = SORT_FIELD[column]
    return (
    <button
      key={column}
      type="button"
      onClick={() => toggleSort(field)}
      className={cn('group flex items-center gap-1 text-left transition-colors hover:text-foreground', className)}
    >
      {t(`reports:columns.${COLUMN_KEY[column]}`)}
      <motion.span
        animate={{ rotate: sort === field && dir === 'desc' ? 180 : 0, opacity: sort === field ? 1 : 0 }}
        transition={spring.ui}
        className="group-hover:opacity-60!"
      >
        <ArrowUp className="size-3" />
      </motion.span>
    </button>
    )
  }

  const open = (r: ReportRow) => void navigate({ to: '/reports/$id', params: { id: String(r.id) } })
  const pager = data && total > PAGE_SIZE && (
    <div className="flex flex-wrap items-center justify-between gap-2 border-t px-4 py-2.5 text-[13px] text-muted-foreground">
      <span className="tabular-nums">{t('common:pagination.range', { from, to, total })}</span>
      <div className="flex gap-2">
        <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setSearch({ page: page - 1 || undefined }, false)}>
          {t('common:actions.previous')}
        </Button>
        <Button variant="outline" size="sm" disabled={to >= total} onClick={() => setSearch({ page: page + 1 }, false)}>
          {t('common:actions.next')}
        </Button>
      </div>
    </div>
  )

  return (
    <>
      <PageHeader
        title={t('reports:title')}
        description={
          <>
            {t('reports:description')}{' '}
            <AnimatePresence mode="popLayout" initial={false}>
              {data && (
                <motion.span key={total} initial={{ opacity: 0, y: 4 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -4 }} className="inline-block text-foreground tabular-nums">
                  · {t('reports:count', { count: total })}
                </motion.span>
              )}
            </AnimatePresence>
          </>
        }
        actions={
          <Button size="sm" onClick={() => openNewIssue(search.projectId)}>
            <Plus />
            {t('common:actions.newIssue')}
          </Button>
        }
      />

      <div className="@container">
      <div className={cn(side && 'items-start gap-6 @5xl:grid @5xl:grid-cols-[13rem_minmax(0,1fr)]')}>
      <div className={cn('mb-4 flex flex-wrap items-center gap-2', side && '@5xl:mb-0 @5xl:flex-col @5xl:items-stretch @5xl:*:w-full')}>
        <Input
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder={t('reports:search')}
          className="h-8 w-72 max-sm:w-full"
          aria-label={t('reports:search')}
        />
        <FilterSelect
          value={search.projectId?.toString()}
          placeholder={t('reports:anyProject')}
          options={(projects.data ?? []).map((p) => ({ value: String(p.id), label: p.name }))}
          onChange={(v) => setSearch({ projectId: v ? Number(v) : undefined })}
        />
        <FilterSelect
          value={search.status}
          placeholder={t('reports:anyStatus')}
          options={REPORT_STATUSES.map((s) => ({ value: s, label: t(`common:reportStatus.${s}`) }))}
          onChange={(v) => setSearch({ status: v as ReportsSearch['status'] })}
        />
        <FilterSelect
          value={search.workflowStatus}
          placeholder={t('reports:anyWorkflow')}
          options={WORKFLOW_STATUSES.map((s) => ({ value: s, label: t(`common:workflowStatus.${s}`) }))}
          onChange={(v) => setSearch({ workflowStatus: v as ReportsSearch['workflowStatus'] })}
        />
        <FilterSelect
          value={search.severity}
          placeholder={t('reports:anySeverity')}
          options={SEVERITIES.map((s) => ({ value: s, label: t(`common:severity.${s}`) }))}
          onChange={(v) => setSearch({ severity: v as ReportsSearch['severity'] })}
        />
        {cards && (
          <div className="flex gap-1">
            <Select value={sort} onValueChange={(v) => setSearch({ sort: v as SortField, dir }, false)}>
              <SelectTrigger size="sm" className="min-w-36 flex-1" aria-label={t('layout:reports.sortBy')}><SelectValue /></SelectTrigger>
              <SelectContent>
                {layout.order.map((c) => <SelectItem key={c} value={SORT_FIELD[c]}>{t(`reports:columns.${COLUMN_KEY[c]}`)}</SelectItem>)}
              </SelectContent>
            </Select>
            <Button
              variant="outline"
              size="icon-sm"
              aria-label={dir === 'asc' ? t('layout:reports.ascending') : t('layout:reports.descending')}
              title={dir === 'asc' ? t('layout:reports.ascending') : t('layout:reports.descending')}
              onClick={() => setSearch({ sort, dir: dir === 'asc' ? 'desc' : 'asc' }, false)}
            >
              <ArrowUp className={cn('transition-transform', dir === 'desc' && 'rotate-180')} />
            </Button>
          </div>
        )}
        <AnimatePresence>
          {filtered && (
            <motion.div initial={{ opacity: 0, x: -4 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, x: -4 }}>
              <Button
                variant="ghost"
                size="sm"
                onClick={() => {
                  setQ('')
                  void navigate({ search: {}, replace: true })
                }}
              >
                <X />
                {t('common:actions.clearFilters')}
              </Button>
            </motion.div>
          )}
        </AnimatePresence>
      </div>

      {reports.isError ? (
        <EmptyState
          icon={SearchX}
          title={t('common:state.error')}
          description={t('common:state.errorDescription')}
          action={<Button size="sm" variant="outline" onClick={() => void reports.refetch()}>{t('common:actions.retry')}</Button>}
        />
      ) : data && data.items.length === 0 ? (
        filtered ? (
          <EmptyState icon={SearchX} title={t('reports:emptyFilteredTitle')} description={t('reports:emptyFilteredDescription')} />
        ) : (
          <EmptyState icon={Inbox} title={t('reports:emptyTitle')} description={t('reports:emptyDescription')} />
        )
      ) : cards ? (
        <div className="overflow-hidden rounded-xl border">
          <motion.div
            animate={{ opacity: reports.isPlaceholderData ? 0.55 : 1 }}
            transition={{ duration: 0.15 }}
            className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,17rem),1fr))] gap-3 bg-muted/20 p-3"
          >
            {data
              ? data.items.map((r) => <ReportCard key={r.id} report={r} columns={columns} onOpen={() => open(r)} language={i18n.language} />)
              : Array.from({ length: 6 }, (_, i) => <Skeleton key={i} className="h-28 rounded-lg" />)}
          </motion.div>
          {pager}
        </div>
      ) : (
        <div className="@container min-w-0">
        <div role="table" className="overflow-hidden rounded-xl border" style={gridColumns(columns)}>
          <div role="row" className={cn(GRID, 'h-10 border-b bg-muted/40 text-xs font-medium text-muted-foreground')}>
            {columns.map((c) => header(c, cn(wideOnly(c, columns), c === 'RECEIVED' && c === columns.at(-1) && 'justify-self-end')))}
          </div>
          <motion.div
            role="rowgroup"
            animate={{ opacity: reports.isPlaceholderData ? 0.55 : 1 }}
            transition={{ duration: 0.15 }}
            onMouseLeave={() => setHovered(null)}
          >
            {!data ? (
              Array.from({ length: 8 }, (_, i) => (
                <div key={i} className={cn(GRID, 'h-12 border-b last:border-b-0')}>
                  {columns.map((c) => <Skeleton key={c} className={cn('h-3 w-3/4', wideOnly(c, columns))} />)}
                </div>
              ))
            ) : (
              <LayoutGroup id="report-rows">
                <AnimatePresence initial={false} mode="popLayout">
                  {data.items.map((r) => (
                    <Row key={r.id} report={r} columns={columns} hovered={hovered === r.id} onHover={() => setHovered(r.id)} onOpen={() => open(r)} language={i18n.language} />
                  ))}
                </AnimatePresence>
              </LayoutGroup>
            )}
          </motion.div>
          {pager}
        </div>
        </div>
      )}
      </div>
      </div>
    </>
  )
}

/** One value of a report, as the table and the cards show it. */
function Cell({ column, report: r, language }: { column: ReportColumn; report: ReportRow; language: string }) {
  switch (column) {
    case 'ID': return <span className="font-mono text-xs text-muted-foreground">#{r.id}</span>
    case 'TITLE': return <span className="block truncate font-medium">{r.title}</span>
    case 'PROJECT': return <span className="block truncate text-muted-foreground">{r.project}</span>
    case 'SEVERITY': return <SeverityBadge severity={r.severity} />
    case 'STATUS': return <ReportStatusBadge status={r.status} />
    case 'WORKFLOW': return <WorkflowLabel status={r.workflowStatus} />
    case 'RECEIVED': return (
      <Tooltip>
        <TooltipTrigger asChild>
          <span className="text-[13px] text-muted-foreground tabular-nums">{formatRelative(r.receivedAt, language)}</span>
        </TooltipTrigger>
        <TooltipContent>{formatDateTime(r.receivedAt, language)}</TooltipContent>
      </Tooltip>
    )
  }
}

function Row({ report: r, columns, hovered, onHover, onOpen, language }: {
  report: ReportRow
  columns: ReportColumn[]
  hovered: boolean
  onHover: () => void
  onOpen: () => void
  language: string
}) {
  return (
    <motion.div
      role="row"
      layout="position"
      {...listItem}
      transition={spring.layout}
      tabIndex={0}
      onMouseEnter={onHover}
      onFocus={onHover}
      onClick={onOpen}
      onKeyDown={(e) => e.key === 'Enter' && onOpen()}
      className={cn(GRID, 'relative h-12 cursor-pointer border-b outline-none last:border-b-0')}
    >
      {hovered && (
        <motion.div layoutId="row-hover" transition={spring.ui} className="absolute inset-0 -z-0 bg-accent/70" />
      )}
      {columns.map((c) => (
        <div key={c} role="cell" className={cn('relative min-w-0', wideOnly(c, columns), c === 'RECEIVED' && c === columns.at(-1) && 'justify-self-end')}>
          <Cell column={c} report={r} language={language} />
        </div>
      ))}
    </motion.div>
  )
}

/** A report as a card: the title, then the layout's other columns that are visible, in its order. */
function ReportCard({ report: r, columns, onOpen, language }: { report: ReportRow; columns: ReportColumn[]; onOpen: () => void; language: string }) {
  const badges = columns.filter((c) => c === 'SEVERITY' || c === 'STATUS')
  const meta = columns.filter((c) => c === 'PROJECT' || c === 'WORKFLOW' || c === 'RECEIVED')
  return (
    <button type="button" onClick={onOpen} className="flex min-w-0 flex-col gap-3 rounded-lg border bg-card p-3 text-left text-sm transition-colors outline-none hover:border-foreground/25 focus-visible:ring-2 focus-visible:ring-ring">
      <span className="flex w-full items-start justify-between gap-2">
        <span className="line-clamp-2 leading-snug font-medium [overflow-wrap:anywhere]">{r.title}</span>
        {columns.includes('ID') && <span className="shrink-0"><Cell column="ID" report={r} language={language} /></span>}
      </span>
      {badges.length > 0 && <span className="flex flex-wrap items-center gap-2">{badges.map((c) => <Cell key={c} column={c} report={r} language={language} />)}</span>}
      {meta.length > 0 && (
        <span className="mt-auto flex w-full flex-wrap items-center gap-x-3 gap-y-1 text-xs *:max-w-full">
          {meta.map((c) => <Cell key={c} column={c} report={r} language={language} />)}
        </span>
      )}
    </button>
  )
}

function FilterSelect({ value, placeholder, options, onChange }: {
  value?: string
  placeholder: string
  options: { value: string; label: string }[]
  onChange: (value: string | undefined) => void
}) {
  return (
    <Select value={value ?? ANY} onValueChange={(v) => onChange(v === ANY ? undefined : v)}>
      <SelectTrigger size="sm" className={cn('min-w-36', value && 'border-foreground/30')}>
        <SelectValue placeholder={placeholder} />
      </SelectTrigger>
      <SelectContent>
        <SelectItem value={ANY}>{placeholder}</SelectItem>
        {options.map((o) => (
          <SelectItem key={o.value} value={o.value}>
            {o.label}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  )
}
