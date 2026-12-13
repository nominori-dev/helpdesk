import { createFileRoute } from '@tanstack/react-router'
import { SshTerminalPage } from '@/features/ssh/terminal-page'
import { requireSsh } from '@/features/ssh/feature'

export const Route = createFileRoute('/_app/ssh/$id')({
  beforeLoad: requireSsh,
  component: function SshTerminal() {
    const { id } = Route.useParams()
    return <SshTerminalPage key={id} id={Number(id)} />
  },
})
