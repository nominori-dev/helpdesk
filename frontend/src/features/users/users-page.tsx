import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { KeyRound, Loader2, MoreHorizontal, Plus, SearchX, Trash2 } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { useEffect, useState } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { z } from 'zod'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { EmptyState } from '@/components/empty-state'
import { FormField } from '@/components/form-field'
import { PageHeader } from '@/components/page-header'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Switch } from '@/components/ui/switch'
import { applyFieldErrors, errorMessage } from '@/lib/api/errors'
import type { UserDto } from '@/lib/api/generated/model'
import { getUserAdminListQueryKey, userAdminCreate, userAdminDelete, userAdminPatch, userAdminSetPassword, useUserAdminList } from '@/lib/api/generated/user-admin/user-admin'
import { listItem, spring } from '@/lib/motion'
import { useMe } from '@/lib/session'
import { cn } from '@/lib/utils'
import { MIN_PASSWORD, PasswordInput } from './password-input'

const ROLES = ['ADMIN', 'USER'] as const

export function UsersPage() {
  const { t } = useTranslation(['users', 'common'])
  const queryClient = useQueryClient()
  const key = getUserAdminListQueryKey()
  const users = useUserAdminList()
  const me = useMe().data
  const [createOpen, setCreateOpen] = useState(false)
  const [passwordFor, setPasswordFor] = useState<UserDto | null>(null)
  const [deleting, setDeleting] = useState<UserDto | null>(null)

  const patch = useMutation({
    mutationFn: ({ id, ...body }: { id: number; role?: UserDto['role']; enabled?: boolean }) => userAdminPatch(id, body),
    onMutate: async ({ id, ...body }) => {
      await queryClient.cancelQueries({ queryKey: key })
      const previous = queryClient.getQueryData<UserDto[]>(key)
      queryClient.setQueryData<UserDto[]>(key, (old) => old?.map((u) => (u.id === id ? { ...u, ...body } : u)))
      return { previous }
    },
    onError: (e, _, ctx) => {
      queryClient.setQueryData(key, ctx?.previous)
      toast.error(errorMessage(e, t('common:state.error')))
    },
    onSettled: () => void queryClient.invalidateQueries({ queryKey: key }),
  })

  const list = [...(users.data ?? [])].sort((a, b) => a.username.localeCompare(b.username))

  return (
    <>
      <PageHeader
        title={t('users:title')}
        description={t('users:description')}
        actions={<Button size="sm" onClick={() => setCreateOpen(true)}><Plus />{t('users:create')}</Button>}
      />
      {users.isError ? (
        <EmptyState icon={SearchX} title={t('common:state.error')} description={t('common:state.errorDescription')} action={<Button size="sm" variant="outline" onClick={() => void users.refetch()}>{t('common:actions.retry')}</Button>} />
      ) : (
        <div className="overflow-hidden rounded-xl border bg-card">
          <div className="grid grid-cols-[minmax(0,1fr)_8rem_5rem_2.5rem] items-center gap-3 border-b bg-muted/30 px-4 py-2.5 text-xs text-muted-foreground">
            <span>{t('users:columns.user')}</span>
            <span>{t('users:columns.role')}</span>
            <span>{t('users:columns.active')}</span>
            <span />
          </div>
          {!users.data ? (
            <div className="grid gap-3 p-4">{Array.from({ length: 3 }, (_, i) => <Skeleton key={i} className="h-9" />)}</div>
          ) : (
            <ul className="divide-y">
              <AnimatePresence initial={false}>
                {list.map((u) => {
                  const self = u.id === me?.id
                  return (
                    <motion.li key={u.id} layout {...listItem} exit={{ opacity: 0, height: 0 }} transition={spring.layout} className={cn('grid grid-cols-[minmax(0,1fr)_8rem_5rem_2.5rem] items-center gap-3 px-4 py-2.5', !u.enabled && 'text-muted-foreground')}>
                      <div className="flex min-w-0 items-center gap-3">
                        <span className="grid size-8 shrink-0 place-items-center rounded-full border bg-muted/50 text-xs font-semibold uppercase">{u.username.slice(0, 2)}</span>
                        <span className="truncate text-sm font-medium">{u.username}</span>
                        {self && <Badge variant="secondary">{t('users:you')}</Badge>}
                      </div>
                      <Select value={u.role} disabled={self} onValueChange={(role) => patch.mutate({ id: u.id, role: role as UserDto['role'] })}>
                        <SelectTrigger size="sm" className="w-full" aria-label={t('users:columns.role')}><SelectValue /></SelectTrigger>
                        <SelectContent>{ROLES.map((r) => <SelectItem key={r} value={r}>{t(`common:role.${r}`)}</SelectItem>)}</SelectContent>
                      </Select>
                      <Switch checked={u.enabled} disabled={self} onCheckedChange={(enabled) => patch.mutate({ id: u.id, enabled })} aria-label={t('users:columns.active')} />
                      <DropdownMenu>
                        <DropdownMenuTrigger asChild>
                          <Button variant="ghost" size="icon-sm" aria-label={t('common:actions.more')}><MoreHorizontal /></Button>
                        </DropdownMenuTrigger>
                        <DropdownMenuContent align="end">
                          <DropdownMenuItem onSelect={() => setPasswordFor(u)}><KeyRound />{t('users:setPassword')}</DropdownMenuItem>
                          {!self && (
                            <>
                              <DropdownMenuSeparator />
                              <DropdownMenuItem variant="destructive" onSelect={() => setDeleting(u)}><Trash2 />{t('common:actions.delete')}</DropdownMenuItem>
                            </>
                          )}
                        </DropdownMenuContent>
                      </DropdownMenu>
                    </motion.li>
                  )
                })}
              </AnimatePresence>
            </ul>
          )}
        </div>
      )}
      <CreateUserDialog open={createOpen} onOpenChange={setCreateOpen} />
      <SetPasswordDialog user={passwordFor} onClose={() => setPasswordFor(null)} />
      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={t('users:deleteTitle', { name: deleting?.username ?? '' })}
        description={t('users:deleteDescription')}
        confirmLabel={t('common:actions.delete')}
        onConfirm={async () => {
          if (!deleting) return
          await userAdminDelete(deleting.id)
          await queryClient.invalidateQueries({ queryKey: key })
          toast.success(t('users:deleted', { name: deleting.username }))
        }}
      />
    </>
  )
}

const createSchema = z.object({
  username: z.string().trim().min(1).max(100),
  password: z.string().min(MIN_PASSWORD),
  role: z.enum(ROLES),
})
type CreateValues = z.infer<typeof createSchema>

function CreateUserDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const { t } = useTranslation(['users', 'common'])
  const queryClient = useQueryClient()
  const { register, handleSubmit, control, formState, reset, setError } = useForm<CreateValues>({ resolver: zodResolver(createSchema), defaultValues: { username: '', password: '', role: 'USER' } })
  useEffect(() => {
    if (open) reset({ username: '', password: '', role: 'USER' })
  }, [open, reset])

  const create = useMutation({
    mutationFn: (v: CreateValues) => userAdminCreate({ username: v.username.trim(), password: v.password, role: v.role }),
    onSuccess: (u) => {
      void queryClient.invalidateQueries({ queryKey: getUserAdminListQueryKey() })
      toast.success(t('users:created', { name: u.username }))
      onOpenChange(false)
    },
    onError: (e) => {
      if (!applyFieldErrors(e, setError, ['username', 'password'])) setError('username', { type: 'server', message: errorMessage(e, t('common:state.error')) })
    },
  })
  const e = formState.errors

  return (
    <Dialog open={open} onOpenChange={(o) => !create.isPending && onOpenChange(o)}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('users:create')}</DialogTitle>
          <DialogDescription>{t('users:createDescription')}</DialogDescription>
        </DialogHeader>
        <form id="create-user" onSubmit={handleSubmit((v) => create.mutate(v))} className="grid gap-4" noValidate>
          <FormField id="user-name" label={t('users:username')} error={e.username ? (e.username.type === 'server' ? e.username.message : t('common:form.required')) : undefined}>
            <Input id="user-name" autoFocus autoComplete="off" aria-invalid={!!e.username} {...register('username')} />
          </FormField>
          <FormField id="user-password" label={t('users:password')} error={e.password ? (e.password.type === 'server' ? e.password.message : t('users:passwordTooShort', { count: MIN_PASSWORD })) : undefined} hint={t('users:passwordHint', { count: MIN_PASSWORD })}>
            <PasswordInput id="user-password" autoComplete="new-password" aria-invalid={!!e.password} {...register('password')} />
          </FormField>
          <FormField id="user-role" label={t('users:columns.role')}>
            <Controller control={control} name="role" render={({ field }) => (
              <Select value={field.value} onValueChange={field.onChange}>
                <SelectTrigger id="user-role" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>{ROLES.map((r) => <SelectItem key={r} value={r}>{t(`common:role.${r}`)}</SelectItem>)}</SelectContent>
              </Select>
            )} />
          </FormField>
        </form>
        <DialogFooter>
          <Button variant="outline" disabled={create.isPending} onClick={() => onOpenChange(false)}>{t('common:actions.cancel')}</Button>
          <Button type="submit" form="create-user" disabled={create.isPending}>{create.isPending && <Loader2 className="animate-spin" />}{t('common:actions.create')}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function SetPasswordDialog({ user, onClose }: { user: UserDto | null; onClose: () => void }) {
  const { t } = useTranslation(['users', 'common'])
  const [password, setPassword] = useState('')
  const [touched, setTouched] = useState(false)
  useEffect(() => {
    if (user) {
      setPassword('')
      setTouched(false)
    }
  }, [user])
  const save = useMutation({
    mutationFn: () => userAdminSetPassword(user!.id, { password }),
    onSuccess: () => {
      toast.success(t('users:passwordSet', { name: user?.username ?? '' }))
      onClose()
    },
    onError: (e) => toast.error(errorMessage(e, t('common:state.error'))),
  })
  const tooShort = password.length < MIN_PASSWORD
  return (
    <Dialog open={!!user} onOpenChange={(o) => !o && !save.isPending && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('users:setPasswordTitle', { name: user?.username ?? '' })}</DialogTitle>
          <DialogDescription>{t('users:setPasswordDescription')}</DialogDescription>
        </DialogHeader>
        <form id="set-password" onSubmit={(e) => { e.preventDefault(); setTouched(true); if (!tooShort) save.mutate() }} noValidate>
          <FormField id="new-password" label={t('users:password')} error={touched && tooShort ? t('users:passwordTooShort', { count: MIN_PASSWORD }) : undefined} hint={t('users:passwordHint', { count: MIN_PASSWORD })}>
            <PasswordInput id="new-password" autoFocus autoComplete="new-password" value={password} aria-invalid={touched && tooShort} onChange={(e) => setPassword(e.target.value)} />
          </FormField>
        </form>
        <DialogFooter>
          <Button variant="outline" disabled={save.isPending} onClick={onClose}>{t('common:actions.cancel')}</Button>
          <Button type="submit" form="set-password" disabled={save.isPending}>{save.isPending && <Loader2 className="animate-spin" />}{t('common:actions.save')}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
