import { createFileRoute } from '@tanstack/react-router'
import { UsersPage } from '@/features/users/users-page'
import { requireAdmin } from '@/lib/guards'

export const Route = createFileRoute('/_app/users')({
  beforeLoad: requireAdmin,
  component: UsersPage,
})
