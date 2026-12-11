import { createFileRoute, Link } from '@tanstack/react-router'
import { ArrowLeft } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { ComingSoon } from '@/components/coming-soon'
import { ReportStatusBadge, SeverityBadge, WorkflowLabel } from '@/components/status'
import { Skeleton } from '@/components/ui/skeleton'
import { useReportDetail } from '@/lib/api/generated/report/report'

export const Route = createFileRoute('/_app/reports/$id')({
  component: function ReportDetail() {
    const { id } = Route.useParams()
    const { t } = useTranslation(['reports', 'common'])
    const detail = useReportDetail(Number(id))
    const report = detail.data?.report
    return (
      <>
        <Link to="/reports" className="mb-4 inline-flex items-center gap-1.5 text-[13px] text-muted-foreground hover:text-foreground">
          <ArrowLeft className="size-3.5" />
          {t('common:nav.reports')}
        </Link>
        {report ? (
          <div className="mb-6 flex flex-wrap items-center gap-3">
            <span className="font-mono text-sm text-muted-foreground">#{report.id}</span>
            <h1 className="text-2xl font-semibold tracking-tight">{report.title}</h1>
            <SeverityBadge severity={report.severity} />
            <ReportStatusBadge status={report.status} />
            <WorkflowLabel status={report.workflowStatus} />
          </div>
        ) : (
          <Skeleton className="mb-6 h-8 w-96" />
        )}
        <ComingSoon title={t('reports:detailTitle', { id })} />
      </>
    )
  },
})
