import { createFileRoute, redirect } from '@tanstack/react-router'
import { AppShell } from '@/components/app-shell'
import { ApiError } from '@/lib/api/http'
import { LayoutProvider, layoutsQuery } from '@/lib/layout'
import { meQuery } from '@/lib/session'

/** Every page except /login: requires a session, renders inside the app shell. */
export const Route = createFileRoute('/_app')({
  beforeLoad: async ({ context, location }) => {
    try {
      // Both before the first render, so that the page never appears in another layout first.
      const [me, layouts] = await Promise.all([context.queryClient.ensureQueryData(meQuery), context.queryClient.ensureQueryData(layoutsQuery)])
      return { me, layouts }
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) throw redirect({ to: '/login', search: { redirect: location.href } })
      throw e
    }
  },
  component: function AppLayout() {
    const { me, layouts } = Route.useRouteContext()
    const live = Route.useRouteContext({ select: (c) => c.queryClient.getQueryData(meQuery.queryKey) })
    return (
      <LayoutProvider initial={layouts}>
        <AppShell me={live ?? me} />
      </LayoutProvider>
    )
  },
})
