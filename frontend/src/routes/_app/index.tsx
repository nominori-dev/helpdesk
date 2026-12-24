import { createFileRoute, redirect } from '@tanstack/react-router'
import { startPath } from '@/components/nav'
import { activeLayout, layoutsQuery } from '@/lib/layout'

/** Opens the start page of the layout in use. */
export const Route = createFileRoute('/_app/')({
  beforeLoad: ({ context }) => {
    const layouts = context.queryClient.getQueryData(layoutsQuery.queryKey) ?? context.layouts
    throw redirect({ to: startPath(activeLayout(layouts).spec, context.me.role === 'ADMIN') })
  },
})
