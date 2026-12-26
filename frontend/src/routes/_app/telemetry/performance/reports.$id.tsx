import { createFileRoute } from '@tanstack/react-router'
import { PerformanceReportPage } from '@/features/performance/report-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/telemetry/performance/reports/$id')({
  beforeLoad: requireAdmin,
  component: function PerformanceReport() {
    const { id } = Route.useParams()
    return <PerformanceReportPage key={id} id={Number(id)} />
  },
})
