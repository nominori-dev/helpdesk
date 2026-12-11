import { createFileRoute } from '@tanstack/react-router'
import { z } from 'zod'
import { ProjectPage } from '@/features/projects/project-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/projects/$id')({
  beforeLoad: requireAdmin,
  validateSearch: z.object({ tab: z.enum(['settings']).optional().catch(undefined) }),
  component: function Project() {
    const { id } = Route.useParams()
    const { tab } = Route.useSearch()
    return <ProjectPage key={id} id={Number(id)} tab={tab ?? 'pipeline'} />
  },
})
