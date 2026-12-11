import { redirect } from '@tanstack/react-router'
import type { CurrentUserDto } from '@/lib/api/generated/model'

/** beforeLoad for admin pages: USER accounts are sent to the reports list (the API rejects them anyway). */
export function requireAdmin({ context }: { context: { me?: CurrentUserDto } }) {
  if (context.me?.role !== 'ADMIN') throw redirect({ to: '/reports' })
}
