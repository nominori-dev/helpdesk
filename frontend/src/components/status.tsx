import { AnimatePresence, motion } from 'motion/react'
import { useTranslation } from 'react-i18next'
import type { ReportRowSeverity, ReportRowStatus, ReportRowWorkflowStatus } from '@/lib/api/generated/model'
import { cn } from '@/lib/utils'

const STATUS_COLOR: Record<ReportRowStatus, string> = {
  NEW: 'bg-status-new',
  PROCESSING: 'bg-status-processing',
  DONE: 'bg-status-success',
  FAILED: 'bg-status-failed',
  MANUAL: 'bg-status-warning',
}

/** Pipeline status: coloured dot (pulsing while processing) + label; the label cross-fades when it changes. */
export function ReportStatusBadge({ status }: { status: ReportRowStatus }) {
  const { t } = useTranslation()
  return (
    <span className="inline-flex items-center gap-1.5 text-[13px]">
      <span className="relative flex size-2">
        {status === 'PROCESSING' && (
          <span className={cn('absolute inline-flex size-full animate-ping rounded-full opacity-60', STATUS_COLOR[status])} />
        )}
        <motion.span layout className={cn('relative inline-flex size-2 rounded-full transition-colors', STATUS_COLOR[status])} />
      </span>
      <AnimatePresence mode="popLayout" initial={false}>
        <motion.span key={status} initial={{ opacity: 0, y: 3 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -3 }}>
          {t(`reportStatus.${status}`)}
        </motion.span>
      </AnimatePresence>
    </span>
  )
}

const SEVERITY_STYLE: Record<ReportRowSeverity, string> = {
  LOW: 'text-muted-foreground border-border',
  MEDIUM: 'text-foreground border-border',
  HIGH: 'text-status-warning border-status-warning/40',
  CRITICAL: 'text-status-failed border-status-failed/40 bg-status-failed/5',
}

export function SeverityBadge({ severity }: { severity: ReportRowSeverity }) {
  const { t } = useTranslation()
  return (
    <span className={cn('inline-flex h-5 items-center rounded-full border px-2 text-xs font-medium', SEVERITY_STYLE[severity])}>
      {t(`severity.${severity}`)}
    </span>
  )
}

export function WorkflowLabel({ status }: { status: ReportRowWorkflowStatus }) {
  const { t } = useTranslation()
  return <span className="text-[13px] text-muted-foreground">{t(`workflowStatus.${status}`)}</span>
}
