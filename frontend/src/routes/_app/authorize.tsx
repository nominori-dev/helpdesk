import { createFileRoute } from '@tanstack/react-router'
import { z } from 'zod'
import { ConsentPage } from '@/features/agents/consent-page'

/** Browser sign-in of an MCP agent (ADR-0011); the backend's /oauth/authorize sends the browser here. */
export const Route = createFileRoute('/_app/authorize')({
  validateSearch: z.object({ request: z.string().catch('') }),
  component: function Authorize() {
    const { request } = Route.useSearch()
    return <ConsentPage key={request} requestId={request} />
  },
})
