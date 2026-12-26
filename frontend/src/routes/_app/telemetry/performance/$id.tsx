import { createFileRoute } from '@tanstack/react-router'
import { PerformanceSourcePage } from '@/features/performance/source-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/telemetry/performance/$id')({
  beforeLoad: requireAdmin,
  component: function PerformanceSource() {
    const { id } = Route.useParams()
    return <PerformanceSourcePage key={id} id={Number(id)} />
  },
})
