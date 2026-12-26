import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from '@tanstack/react-router'
import {
  ArrowLeft, Check, CheckCircle2, ChevronDown, CircleDashed, ExternalLink, FolderInput, Loader2, MoreHorizontal,
  RotateCw, SearchX, Trash2, XCircle,
} from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { Fragment, type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { EmptyState } from '@/components/empty-state'
import { HiddenItems } from '@/components/hidden-items'
import { Markdown } from '@/components/markdown'
import { Section } from '@/components/section'
import { ReportStatusBadge, SeverityBadge } from '@/components/status'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuRadioGroup, DropdownMenuRadioItem,
  DropdownMenuSeparator, DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { errorMessage } from '@/lib/api/errors'
import { ApiError } from '@/lib/api/http'
import { invalidateReports } from '@/lib/api/invalidate'
import type { ReportDetailResponse, ReportDetailSpecOrderItem, ReportExecutionDto } from '@/lib/api/generated/model'
import { useProjectList } from '@/lib/api/generated/project/project'
import {
  getReportDetailQueryKey, reportAssign, reportDelete, reportMoveToWorkflow, reportRerun, useReportDetail,
} from '@/lib/api/generated/report/report'
import { blockLabel } from '@/features/layout/labels'
import { CUSTOMIZE_NS } from '@/features/layout/namespaces'
import { PluginPanel } from '@/features/plugins/plugin-panel'
import { usePluginUi } from '@/features/plugins/use-plugin-ui'
import { formatDateTime, formatRelative } from '@/lib/format'
import { useLayoutSpec } from '@/lib/layout'
import { spring } from '@/lib/motion'
import { useMe } from '@/lib/session'
import { cn } from '@/lib/utils'
import { LinkedIssues } from './linked-issues'
import { usePipelineEvents } from './use-pipeline-events'

const WORKFLOW = ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'] as const
type Workflow = (typeof WORKFLOW)[number]

export function ReportDetailPage({ id }: { id: number }) {
  const { t, i18n } = useTranslation(CUSTOMIZE_NS)
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const isAdmin = useMe().data?.role === 'ADMIN'
  const key = getReportDetailQueryKey(id)
  const detail = useReportDetail(id)
  const live = usePipelineEvents(id)
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [assignOpen, setAssignOpen] = useState(false)
  const layout = useLayoutSpec().report
  const [revealed, setRevealed] = useState(false)
  const projectId = detail.data?.report.project.id
  const pluginMain = usePluginUi('report.main', projectId)
  const pluginSide = usePluginUi('report.sidebar', projectId)

  const workflow = useMutation({
    mutationFn: (status: Workflow) => reportMoveToWorkflow(id, { status }),
    onMutate: async (status) => {
      await queryClient.cancelQueries({ queryKey: key })
      const previous = queryClient.getQueryData<ReportDetailResponse>(key)
      queryClient.setQueryData<ReportDetailResponse>(key, (old) => (old ? { ...old, report: { ...old.report, workflowStatus: status } } : old))
      return { previous }
    },
    onError: (e, _, ctx) => {
      queryClient.setQueryData(key, ctx?.previous)
      toast.error(errorMessage(e, t('common:state.error')))
    },
    onSettled: () => void invalidateReports(queryClient),
  })

  const rerun = useMutation({
    mutationFn: () => reportRerun(id),
    onSuccess: () => {
      toast.success(t('reports:detail.rerunStarted'))
      void invalidateReports(queryClient)
    },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })

  if (detail.isError) {
    const notFound = detail.error instanceof ApiError && detail.error.status === 404
    return (
      <EmptyState
        icon={SearchX}
        title={notFound ? t('reports:detail.notFound', { id }) : t('common:state.error')}
        description={notFound ? undefined : t('common:state.errorDescription')}
        action={
          <Button size="sm" variant="outline" asChild>
            <Link to="/reports">{t('common:actions.back')}</Link>
          </Button>
        }
      />
    )
  }

  const data = detail.data
  const report = data?.report
  const running = report?.status === 'PROCESSING' || (live?.kind !== 'RUN_FINISHED' && live !== null && live.reportStatus === 'PROCESSING')

  // Every block of the page; the layout decides where each goes. Null: this report has nothing to show there.
  const blocks: Record<ReportDetailSpecOrderItem, ReactNode> = {
    DESCRIPTION: report && (
      <Section title={t('reports:detail.description')}>
        {report.description ? <p className="text-sm whitespace-pre-wrap">{report.description}</p> : <Muted>{t('reports:detail.none')}</Muted>}
      </Section>
    ),
    REPRO_STEPS: report?.reproSteps && (
      <Section title={t('reports:detail.reproSteps')}>
        <p className="text-sm whitespace-pre-wrap">{report.reproSteps}</p>
      </Section>
    ),
    STACK_TRACE: report?.stackTrace && (
      <Collapsible title={t('reports:detail.stackTrace')} lines={report.stackTrace.split('\n').length}>
        <pre className="max-h-96 overflow-auto p-4 font-mono text-xs leading-relaxed">{report.stackTrace}</pre>
      </Collapsible>
    ),
    SUMMARY: report?.summaryMarkdown && (
      <Section title={t('reports:detail.summary')} hint={t('reports:detail.summaryHint')}>
        <Markdown>{report.summaryMarkdown}</Markdown>
      </Section>
    ),
    METADATA: report?.metadata && (
      <Collapsible title={t('reports:detail.metadata')}>
        <pre className="max-h-80 overflow-auto p-4 font-mono text-xs leading-relaxed">{prettyJson(report.metadata)}</pre>
      </Collapsible>
    ),
    DETAILS: (
      <Section title={t('reports:detail.details')}>
        {!report ? (
          <div className="grid gap-3">{Array.from({ length: 5 }, (_, i) => <Skeleton key={i} className="h-4" />)}</div>
        ) : (
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2.5 text-[13px]">
            <Detail label={t('reports:columns.project')}>
              {isAdmin ? (
                <Link to="/projects/$id" params={{ id: String(report.project.id) }} className="hover:underline">{report.project.name}</Link>
              ) : report.project.name}
            </Detail>
            {report.originalProjectName && report.originalProjectName !== report.project.name && (
              <Detail label={t('reports:detail.originalProject')}>{report.originalProjectName}</Detail>
            )}
            <Detail label={t('reports:detail.source')}>
              {t(`common:source.${report.source}`)}
              {report.createdByAgent && <span className="text-muted-foreground"> · {report.createdByAgent}</span>}
            </Detail>
            <Detail label={t('reports:columns.received')}>{formatDateTime(report.receivedAt, i18n.language)}</Detail>
            <Detail label={t('reports:detail.appVersion')}>{report.appVersion || '—'}</Detail>
            <Detail label={t('reports:detail.os')}>{report.os || '—'}</Detail>
          </dl>
        )}
      </Section>
    ),
    PIPELINE: (
      <Section title={t('reports:detail.pipeline')}>
        <Timeline executions={data?.executions} loading={!data} running={running} liveStep={running ? live?.step : null} isDefault={report?.project.isDefault} />
      </Section>
    ),
    LINKED_ISSUES: <LinkedIssues reportId={id} />,
  }
  const present = layout.order.filter((b) => blocks[b])
  const hiddenBlocks = report ? present.filter((b) => layout.hidden.includes(b)) : []
  const placed = present.filter((b) => revealed || !layout.hidden.includes(b))
  const mainBlocks = placed.filter((b) => !layout.sidebar.includes(b))
  const sideBlocks = placed.filter((b) => layout.sidebar.includes(b))
  // Plugins come after the layout's own blocks; they are not part of a layout.
  const mainPlugins = report ? pluginMain : []
  const sidePlugins = report ? pluginSide : []
  const hasMain = mainBlocks.length + mainPlugins.length > 0 || !report
  const hasSide = sideBlocks.length + sidePlugins.length > 0
  const twoColumns = layout.sidebarPosition !== 'BELOW' && hasMain && hasSide

  return (
    <>
      <Link to="/reports" className="mb-4 inline-flex items-center gap-1.5 text-[13px] text-muted-foreground transition-colors hover:text-foreground">
        <ArrowLeft className="size-3.5" />
        {t('common:nav.reports')}
      </Link>

      {/* Header */}
      <div className="mb-8 flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          {report ? (
            <>
              <div className="mb-2 flex flex-wrap items-center gap-2">
                <span className="font-mono text-[13px] text-muted-foreground">#{report.id}</span>
                <SeverityBadge severity={report.severity} />
                <ReportStatusBadge status={report.status} />
              </div>
              <h1 className="text-2xl font-semibold tracking-tight break-words">{report.title}</h1>
              <p className="mt-1 text-[13px] text-muted-foreground">
                {t('reports:detail.receivedIn', { project: report.project.name, when: formatRelative(report.receivedAt, i18n.language) })}
              </p>
            </>
          ) : (
            <div className="grid gap-2">
              <Skeleton className="h-5 w-40" />
              <Skeleton className="h-8 w-96 max-w-full" />
              <Skeleton className="h-4 w-56" />
            </div>
          )}
        </div>
        {report && (
          <div className="flex flex-wrap items-center gap-2">
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <Button variant="outline" size="sm" className="min-w-36 justify-between">
                  <AnimatePresence mode="popLayout" initial={false}>
                    <motion.span key={report.workflowStatus} initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -6 }} transition={spring.ui}>
                      {t(`common:workflowStatus.${report.workflowStatus}`)}
                    </motion.span>
                  </AnimatePresence>
                  <ChevronDown className="text-muted-foreground" />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end">
                <DropdownMenuRadioGroup value={report.workflowStatus} onValueChange={(v) => workflow.mutate(v as Workflow)}>
                  {WORKFLOW.map((w) => (
                    <DropdownMenuRadioItem key={w} value={w}>{t(`common:workflowStatus.${w}`)}</DropdownMenuRadioItem>
                  ))}
                </DropdownMenuRadioGroup>
              </DropdownMenuContent>
            </DropdownMenu>
            <Button variant="outline" size="sm" disabled={rerun.isPending || running || report.project.isDefault} onClick={() => rerun.mutate()} title={report.project.isDefault ? t('reports:detail.rerunDefault') : undefined}>
              {rerun.isPending || running ? <Loader2 className="animate-spin" /> : <RotateCw />}
              {t('common:actions.rerun')}
            </Button>
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <Button variant="outline" size="icon-sm" aria-label={t('common:actions.more')}>
                  <MoreHorizontal />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end">
                <DropdownMenuItem onSelect={() => setAssignOpen(true)}>
                  <FolderInput />
                  {t('reports:detail.assign')}
                </DropdownMenuItem>
                {isAdmin && (
                  <>
                    <DropdownMenuSeparator />
                    <DropdownMenuItem variant="destructive" onSelect={() => setConfirmDelete(true)}>
                      <Trash2 />
                      {t('common:actions.delete')}
                    </DropdownMenuItem>
                  </>
                )}
              </DropdownMenuContent>
            </DropdownMenu>
          </div>
        )}
      </div>

      <div className="@container">
        <div className={cn('grid gap-6', twoColumns && (layout.sidebarPosition === 'LEFT' ? '@min-[56rem]:grid-cols-[20rem_minmax(0,1fr)]' : '@min-[56rem]:grid-cols-[minmax(0,1fr)_20rem]'))}>
          {hasMain && (
            <div className="grid min-w-0 content-start gap-6">
              {!report && (
                <>
                  <Skeleton className="h-40 rounded-xl" />
                  <Skeleton className="h-28 rounded-xl" />
                </>
              )}
              {mainBlocks.map((b) => <Fragment key={b}>{blocks[b]}</Fragment>)}
              {mainPlugins.map((ui) => <PluginPanel key={`${ui.plugin}/${ui.key}`} ui={ui} reportId={id} />)}
            </div>
          )}
          {hasSide && (
            <aside className={cn('grid min-w-0 content-start gap-6', layout.sidebarPosition === 'BELOW' ? '@2xl:grid-cols-2' : layout.sidebarPosition === 'LEFT' && '@min-[56rem]:order-first')}>
              {sideBlocks.map((b) => <Fragment key={b}>{blocks[b]}</Fragment>)}
              {sidePlugins.map((ui) => <PluginPanel key={`${ui.plugin}/${ui.key}`} ui={ui} reportId={id} />)}
            </aside>
          )}
        </div>
      </div>
      <div className="mt-4 grid">
        <HiddenItems labels={hiddenBlocks.map((b) => blockLabel(t, b))} revealed={revealed} onToggle={() => setRevealed((r) => !r)} />
      </div>

      {report && (
        <>
          <AssignDialog
            open={assignOpen}
            onOpenChange={setAssignOpen}
            currentProjectId={report.project.id}
            onAssign={async (projectId) => {
              await reportAssign(id, { projectId })
              toast.success(t('reports:detail.assigned'))
              void invalidateReports(queryClient)
            }}
          />
          <ConfirmDialog
            open={confirmDelete}
            onOpenChange={setConfirmDelete}
            title={t('reports:detail.deleteTitle', { id })}
            description={t('reports:detail.deleteDescription')}
            confirmLabel={t('common:actions.delete')}
            onConfirm={async () => {
              await reportDelete(id)
              queryClient.removeQueries({ queryKey: key })
              void invalidateReports(queryClient)
              toast.success(t('reports:detail.deleted', { id }))
              void navigate({ to: '/reports' })
            }}
          />
        </>
      )}
    </>
  )
}

function Collapsible({ title, lines, children }: { title: string; lines?: number; children: ReactNode }) {
  const [open, setOpen] = useState(false)
  return (
    <section className="overflow-hidden rounded-xl border bg-card">
      <button type="button" aria-expanded={open} onClick={() => setOpen((o) => !o)} className="flex w-full items-center justify-between gap-3 px-4 py-3 text-left transition-colors hover:bg-muted/40">
        <h2 className="text-[13px] font-medium">{title}</h2>
        <span className="flex items-center gap-2 text-xs text-muted-foreground">
          {lines !== undefined && <span className="tabular-nums">{lines}</span>}
          <motion.span animate={{ rotate: open ? 180 : 0 }} transition={spring.ui}><ChevronDown className="size-4" /></motion.span>
        </span>
      </button>
      <AnimatePresence initial={false}>
        {open && (
          <motion.div initial={{ height: 0, opacity: 0 }} animate={{ height: 'auto', opacity: 1 }} exit={{ height: 0, opacity: 0 }} transition={spring.layout} className="border-t bg-muted/30">
            {children}
          </motion.div>
        )}
      </AnimatePresence>
    </section>
  )
}

const Muted = ({ children }: { children: ReactNode }) => <p className="text-sm text-muted-foreground">{children}</p>

function Detail({ label, children }: { label: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="min-w-0 truncate text-right">{children}</dd>
    </>
  )
}

function prettyJson(raw: string) {
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
}

const EXEC_ICON = {
  SUCCESS: <CheckCircle2 className="size-4 text-status-success" />,
  FAILED: <XCircle className="size-4 text-status-failed" />,
  SKIPPED: <CircleDashed className="size-4 text-muted-foreground" />,
} as Record<string, ReactNode>

function Timeline({ executions, loading, running, liveStep, isDefault }: {
  executions?: ReportExecutionDto[]
  loading: boolean
  running: boolean
  liveStep?: string | null
  isDefault?: boolean
}) {
  const { t, i18n } = useTranslation(['reports', 'common'])
  if (loading) return <div className="grid gap-3">{Array.from({ length: 3 }, (_, i) => <Skeleton key={i} className="h-10" />)}</div>
  const items = [...(executions ?? [])].sort((a, b) => a.startedAt.localeCompare(b.startedAt))
  if (!items.length && !running) {
    return <Muted>{isDefault ? t('reports:detail.noPipelineDefault') : t('reports:detail.noRuns')}</Muted>
  }
  return (
    <ol className="relative grid gap-4">
      <span aria-hidden className="absolute top-2 bottom-2 left-[7.5px] w-px bg-border" />
      <AnimatePresence initial={false}>
        {items.map((e, i) => (
          <motion.li key={`${e.startedAt}-${e.step}-${i}`} layout initial={{ opacity: 0, x: -6 }} animate={{ opacity: 1, x: 0 }} transition={spring.ui} className="relative flex gap-3">
            <span className="relative z-10 mt-0.5 rounded-full bg-card">{EXEC_ICON[e.status] ?? <Check className="size-4" />}</span>
            <div className="min-w-0 flex-1">
              <div className="flex items-baseline justify-between gap-2">
                <p className="truncate text-[13px] font-medium">{e.step}</p>
                <time className="shrink-0 text-xs text-muted-foreground tabular-nums" title={formatDateTime(e.startedAt, i18n.language)}>
                  {formatRelative(e.startedAt, i18n.language)}
                </time>
              </div>
              <p title={e.message ?? undefined} className={cn('line-clamp-4 text-xs [overflow-wrap:anywhere]', e.status === 'FAILED' ? 'text-status-failed' : 'text-muted-foreground')}>
                {t(`common:execStatus.${e.status as 'SUCCESS'}`, { defaultValue: e.status })}
                {e.message ? ` · ${e.message}` : ''}
              </p>
              {e.resultUrl && (
                <a href={e.resultUrl} target="_blank" rel="noreferrer" className="mt-0.5 inline-flex max-w-full items-center gap-1 text-xs underline-offset-4 hover:underline">
                  <span className="truncate">{e.resultUrl}</span>
                  <ExternalLink className="size-3 shrink-0" />
                </a>
              )}
            </div>
          </motion.li>
        ))}
        {running && (
          <motion.li key="running" layout initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} className="relative flex gap-3">
            <span className="relative z-10 mt-0.5 rounded-full bg-card"><Loader2 className="size-4 animate-spin text-status-processing" /></span>
            <p className="text-[13px] text-muted-foreground">{liveStep ? t('reports:detail.runningStep', { step: liveStep }) : t('reports:detail.running')}</p>
          </motion.li>
        )}
      </AnimatePresence>
    </ol>
  )
}

function AssignDialog({ open, onOpenChange, currentProjectId, onAssign }: {
  open: boolean
  onOpenChange: (o: boolean) => void
  currentProjectId: number
  onAssign: (projectId: number) => Promise<void>
}) {
  const { t } = useTranslation(['reports', 'common'])
  const projects = useProjectList({ query: { enabled: open } })
  const [value, setValue] = useState('')
  const [pending, setPending] = useState(false)
  const choices = (projects.data ?? []).filter((p) => p.id !== currentProjectId)

  const submit = async () => {
    setPending(true)
    try {
      await onAssign(Number(value))
      onOpenChange(false)
      setValue('')
    } catch (e) {
      toast.error(errorMessage(e, t('common:state.error')))
    } finally {
      setPending(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={(o) => !pending && onOpenChange(o)}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('reports:detail.assignTitle')}</DialogTitle>
          <DialogDescription>{t('reports:detail.assignDescription')}</DialogDescription>
        </DialogHeader>
        <Select value={value} onValueChange={setValue}>
          <SelectTrigger className="w-full" aria-label={t('reports:columns.project')}>
            <SelectValue placeholder={t('reports:newIssue.pickProject')} />
          </SelectTrigger>
          <SelectContent>
            {choices.map((p) => <SelectItem key={p.id} value={String(p.id)}>{p.name}</SelectItem>)}
          </SelectContent>
        </Select>
        <DialogFooter>
          <Button variant="outline" disabled={pending} onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
          <Button disabled={!value || pending} onClick={() => void submit()}>
            {pending && <Loader2 className="animate-spin" />}
            {t('reports:detail.assignSubmit')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
