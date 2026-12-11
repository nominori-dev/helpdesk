import { createFileRoute } from '@tanstack/react-router'
import { ReportsPage } from '@/features/reports/reports-page'
import { reportsSearchSchema } from '@/features/reports/search'

export const Route = createFileRoute('/_app/reports/')({
  validateSearch: reportsSearchSchema,
  component: function Reports() {
    return <ReportsPage search={Route.useSearch()} />
  },
})
