import { createFileRoute } from '@tanstack/react-router'
import { PerformancePage } from '@/features/performance/performance-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/telemetry/performance/')({
  beforeLoad: requireAdmin,
  component: PerformancePage,
})
