import { createFileRoute, redirect } from '@tanstack/react-router'
import { AppShell } from '@/components/app-shell'
import { ApiError } from '@/lib/api/http'
import { meQuery } from '@/lib/session'

/** Every page except /login: requires a session, renders inside the app shell. */
export const Route = createFileRoute('/_app')({
  beforeLoad: async ({ context, location }) => {
    try {
      return { me: await context.queryClient.ensureQueryData(meQuery) }
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) throw redirect({ to: '/login', search: { redirect: location.href } })
      throw e
    }
  },
  component: function AppLayout() {
    const { me } = Route.useRouteContext()
    const live = Route.useRouteContext({ select: (c) => c.queryClient.getQueryData(meQuery.queryKey) })
    return <AppShell me={live ?? me} />
  },
})
