import { createFileRoute, redirect } from '@tanstack/react-router'
import { z } from 'zod'
import { LoginPage } from '@/features/login/login-page'
import { meQuery } from '@/lib/session'

export const Route = createFileRoute('/login')({
  validateSearch: z.object({ redirect: z.string().optional().catch(undefined) }),
  beforeLoad: async ({ context, search }) => {
    // Already signed in: skip the login page.
    const me = await context.queryClient.ensureQueryData(meQuery).catch(() => null)
    if (!me) return
    if (search.redirect?.startsWith('/') && !search.redirect.startsWith('//')) throw redirect({ href: search.redirect })
    throw redirect({ to: '/reports' })
  },
  component: function Login() {
    const { redirect: target } = Route.useSearch()
    return <LoginPage redirect={target} />
  },
})
