import { createFileRoute } from '@tanstack/react-router'
import { PluginsPage } from '@/features/plugins/plugins-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/plugins')({
  beforeLoad: requireAdmin,
  component: PluginsPage,
})
