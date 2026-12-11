import { createFileRoute } from '@tanstack/react-router'
import { z } from 'zod'
import { BoardPage } from '@/features/board/board-page'

export const Route = createFileRoute('/_app/board')({
  validateSearch: z.object({ projectId: z.coerce.number().int().positive().optional().catch(undefined) }),
  component: function Board() {
    return <BoardPage projectId={Route.useSearch().projectId} />
  },
})
