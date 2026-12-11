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
import { listItem, spring } from '@/lib/motion'
import { cn } from '@/lib/utils'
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
/** Project and workflow columns collapse below the lg breakpoint so the title keeps its room. */
const GRID =
  'grid grid-cols-[3.5rem_minmax(0,1fr)_6.5rem_7.5rem_7rem] lg:grid-cols-[4.5rem_minmax(0,1fr)_9rem_6.5rem_8rem_7rem_7.5rem] items-center gap-3 px-4'
const WIDE = 'max-lg:hidden'

export function ReportsPage({ search }: { search: ReportsSearch }) {
  const openNewIssue = useNewIssue()
  const { t, i18n } = useTranslation(['reports', 'common'])
  const navigate = useNavigate({ from: '/reports/' })
  const setSearch = (patch: Partial<ReportsSearch>, resetPage = true) =>
    void navigate({ search: (prev) => ({ ...prev, ...patch, ...(resetPage ? { page: undefined } : {}) }), replace: true })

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

  const header = (field: SortField, label: string, className?: string) => (
    <button
      type="button"
      onClick={() => toggleSort(field)}
      className={cn('group flex items-center gap-1 text-left transition-colors hover:text-foreground', className)}
    >
      {label}
      <motion.span
        animate={{ rotate: sort === field && dir === 'desc' ? 180 : 0, opacity: sort === field ? 1 : 0 }}
        transition={spring.ui}
        className="group-hover:opacity-60!"
      >
        <ArrowUp className="size-3" />
      </motion.span>
    </button>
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

      <div className="mb-4 flex flex-wrap items-center gap-2">
        <Input
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder={t('reports:search')}
          className="h-8 w-72"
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
      ) : (
        <div role="table" className="overflow-hidden rounded-xl border">
          <div role="row" className={cn(GRID, 'h-10 border-b bg-muted/40 text-xs font-medium text-muted-foreground')}>
            {header('id', t('reports:columns.id'))}
            {header('title', t('reports:columns.title'))}
            {header('project', t('reports:columns.project'), WIDE)}
            {header('severity', t('reports:columns.severity'))}
            {header('status', t('reports:columns.status'))}
            {header('workflowStatus', t('reports:columns.workflow'), WIDE)}
            {header('receivedAt', t('reports:columns.received'), 'justify-self-end')}
          </div>
          <motion.div
            role="rowgroup"
            animate={{ opacity: reports.isPlaceholderData ? 0.55 : 1 }}
            transition={{ duration: 0.15 }}
            onMouseLeave={() => setHovered(null)}
          >
            {!data ? (
              Array.from({ length: 8 }, (_, i) => <SkeletonRow key={i} />)
            ) : (
              <LayoutGroup id="report-rows">
                <AnimatePresence initial={false} mode="popLayout">
                  {data.items.map((r) => (
                    <Row
                      key={r.id}
                      report={r}
                      hovered={hovered === r.id}
                      onHover={() => setHovered(r.id)}
                      onOpen={() => void navigate({ to: '/reports/$id', params: { id: String(r.id) } })}
                      language={i18n.language}
                    />
                  ))}
                </AnimatePresence>
              </LayoutGroup>
            )}
          </motion.div>
          {data && total > PAGE_SIZE && (
            <div className="flex items-center justify-between border-t px-4 py-2.5 text-[13px] text-muted-foreground">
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
          )}
        </div>
      )}
    </>
  )
}

function Row({ report: r, hovered, onHover, onOpen, language }: {
  report: ReportRow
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
      <span className="relative font-mono text-xs text-muted-foreground">#{r.id}</span>
      <span className="relative truncate font-medium">{r.title}</span>
      <span className={cn('relative truncate text-muted-foreground', WIDE)}>{r.project}</span>
      <span className="relative"><SeverityBadge severity={r.severity} /></span>
      <span className="relative"><ReportStatusBadge status={r.status} /></span>
      <span className={cn('relative', WIDE)}><WorkflowLabel status={r.workflowStatus} /></span>
      <Tooltip>
        <TooltipTrigger asChild>
          <span className="relative justify-self-end text-[13px] text-muted-foreground tabular-nums">
            {formatRelative(r.receivedAt, language)}
          </span>
        </TooltipTrigger>
        <TooltipContent>{formatDateTime(r.receivedAt, language)}</TooltipContent>
      </Tooltip>
    </motion.div>
  )
}

function SkeletonRow() {
  return (
    <div className={cn(GRID, 'h-12 border-b last:border-b-0')}>
      <Skeleton className="h-3 w-10" />
      <Skeleton className="h-3 w-3/4" />
      <Skeleton className={cn('h-3 w-20', WIDE)} />
      <Skeleton className="h-5 w-16 rounded-full" />
      <Skeleton className="h-3 w-20" />
      <Skeleton className={cn('h-3 w-16', WIDE)} />
      <Skeleton className="h-3 w-16 justify-self-end" />
    </div>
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
