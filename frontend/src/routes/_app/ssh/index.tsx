import { createFileRoute } from '@tanstack/react-router'
import { SshHostsPage } from '@/features/ssh/hosts-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/ssh/')({
  beforeLoad: requireAdmin,
  component: SshHostsPage,
})
