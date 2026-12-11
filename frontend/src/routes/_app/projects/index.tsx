import { createFileRoute } from '@tanstack/react-router'
import { ProjectsPage } from '@/features/projects/projects-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/projects/')({
  beforeLoad: requireAdmin,
  component: ProjectsPage,
})
