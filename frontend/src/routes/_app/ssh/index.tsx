import { createFileRoute } from '@tanstack/react-router'
import { SshHostsPage } from '@/features/ssh/hosts-page'
import { requireSsh } from '@/features/ssh/feature'

export const Route = createFileRoute('/_app/ssh/')({
  beforeLoad: requireSsh,
  component: SshHostsPage,
})
