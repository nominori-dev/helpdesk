import { createFileRoute } from '@tanstack/react-router'
import { ReportDetailPage } from '@/features/reports/report-detail-page'

export const Route = createFileRoute('/_app/reports/$id')({
  component: function ReportDetail() {
    const { id } = Route.useParams()
    return <ReportDetailPage key={id} id={Number(id)} />
  },
})
