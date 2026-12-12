import { createFileRoute } from '@tanstack/react-router'
import { SshTerminalPage } from '@/features/ssh/terminal-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/ssh/$id')({
  beforeLoad: requireAdmin,
  component: function SshTerminal() {
    const { id } = Route.useParams()
    return <SshTerminalPage key={id} id={Number(id)} />
  },
})
