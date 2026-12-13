import { redirect } from '@tanstack/react-router'
import type { CurrentUserDto } from '@/lib/api/generated/model'
import { requireAdmin } from '@/lib/guards'

/**
 * Web SSH is deprecated and disabled pending a security review (ADR-0009). The backend creates no SSH endpoints
 * unless `helpdesk.ssh.enabled=true`; the UI is hidden unless the frontend is also built with `VITE_SSH_ENABLED=true`.
 */
export const SSH_ENABLED = import.meta.env.VITE_SSH_ENABLED === 'true'

/** beforeLoad for the SSH pages: admins only, and only while the deprecated feature is switched on. */
export function requireSsh(ctx: { context: { me?: CurrentUserDto } }) {
  if (!SSH_ENABLED) throw redirect({ to: '/reports' })
  requireAdmin(ctx)
}
