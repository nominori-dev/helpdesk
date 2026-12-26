import { createFileRoute } from '@tanstack/react-router'
import { PluginPage } from '@/features/plugins/plugin-page'

/** Pages plugins add; `/plugins` is where admins manage plugins. */
export const Route = createFileRoute('/_app/plugin/$plugin/$page')({
  component: function Page() {
    const { plugin, page } = Route.useParams()
    return <PluginPage key={`${plugin}/${page}`} plugin={plugin} page={page} />
  },
})
