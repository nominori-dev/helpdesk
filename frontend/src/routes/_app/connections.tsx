import { createFileRoute } from '@tanstack/react-router'
import { ConnectionsPage } from '@/features/connections/connections-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/connections')({
  beforeLoad: requireAdmin,
  component: ConnectionsPage,
})
