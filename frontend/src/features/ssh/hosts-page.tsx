import { Link } from '@tanstack/react-router'
import { Plus, SearchX, Server, Settings2, ShieldAlert, ShieldCheck } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/empty-state'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { VaultGate } from '@/features/vault/vault-gate'
import type { SshHostDto } from '@/lib/api/generated/model'
import { useSshList, useSshSessions } from '@/lib/api/generated/ssh/ssh'
import { HostSheet } from './host-sheet'
import { KeysCard } from './keys-card'

/** Servers admins can open a web terminal to, their browser keys, and recent sessions (ADR-0009). */
export function SshHostsPage() {
  const { t } = useTranslation(['ssh', 'common'])
  const hosts = useSshList()
  const [sheet, setSheet] = useState<{ open: boolean; host: SshHostDto | null }>({ open: false, host: null })

  return (
    <>
      <PageHeader
        title={t('ssh:title')}
        description={t('ssh:description')}
        actions={<Button size="sm" onClick={() => setSheet({ open: true, host: null })}><Plus />{t('ssh:hosts.create')}</Button>}
      />
      <div className="grid gap-6">
        {hosts.isError ? (
          <EmptyState icon={SearchX} title={t('common:state.error')} description={t('common:state.errorDescription')} action={<Button size="sm" variant="outline" onClick={() => void hosts.refetch()}>{t('common:actions.retry')}</Button>} />
        ) : !hosts.data ? (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">{[0, 1, 2].map((i) => <Skeleton key={i} className="h-24 rounded-xl" />)}</div>
        ) : hosts.data.length === 0 ? (
          <EmptyState
            icon={Server}
            title={t('ssh:hosts.emptyTitle')}
            description={t('ssh:hosts.emptyDescription')}
            action={<Button size="sm" variant="outline" onClick={() => setSheet({ open: true, host: null })}><Plus />{t('ssh:hosts.create')}</Button>}
          />
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {hosts.data.map((h) => (
              <div key={h.id} className="group relative rounded-xl border bg-card transition-colors hover:border-foreground/30">
                <Link to="/ssh/$id" params={{ id: String(h.id) }} className="flex items-start gap-3 p-4">
                  <span className="mt-0.5 flex size-8 shrink-0 items-center justify-center rounded-full bg-muted"><Server className="size-4" /></span>
                  <span className="min-w-0">
                    <span className="block truncate font-medium">{h.name}</span>
                    <span className="block truncate font-mono text-xs text-muted-foreground">{h.defaultUser}@{h.host}{h.port !== 22 ? `:${h.port}` : ''}</span>
                    <span className="mt-1 flex items-center gap-1 text-xs text-muted-foreground">
                      {h.hostKeyFingerprint
                        ? <><ShieldCheck className="size-3.5 text-status-success" />{t('ssh:hosts.trusted')}</>
                        : <><ShieldAlert className="size-3.5 text-status-warning" />{t('ssh:hosts.untrusted')}</>}
                    </span>
                  </span>
                </Link>
                <Button
                  size="icon" variant="ghost" aria-label={t('ssh:hosts.edit', { name: h.name })}
                  className="absolute right-2 top-2 opacity-0 transition-opacity group-hover:opacity-100 focus-visible:opacity-100"
                  onClick={() => setSheet({ open: true, host: h })}
                >
                  <Settings2 />
                </Button>
              </div>
            ))}
          </div>
        )}
        <VaultGate purpose={t('ssh:vaultPurpose')}>
          <KeysCard />
        </VaultGate>
        <SessionLog />
      </div>
      <HostSheet open={sheet.open} host={sheet.host} onOpenChange={(open) => setSheet((s) => ({ ...s, open }))} />
    </>
  )
}

function SessionLog() {
  const { t, i18n } = useTranslation(['ssh', 'common'])
  const sessions = useSshSessions({ limit: 20 })
  const time = (iso?: string | null) => iso ? new Date(iso).toLocaleString(i18n.language, { dateStyle: 'short', timeStyle: 'short' }) : '—'
  if (!sessions.data?.length) return null
  return (
    <section className="grid gap-2">
      <h2 className="font-medium">{t('ssh:log.title')}</h2>
      <p className="text-[13px] text-muted-foreground">{t('ssh:log.description')}</p>
      <div className="rounded-xl border bg-card">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t('ssh:log.user')}</TableHead>
              <TableHead>{t('ssh:log.target')}</TableHead>
              <TableHead>{t('ssh:log.started')}</TableHead>
              <TableHead>{t('ssh:log.ended')}</TableHead>
              <TableHead>{t('ssh:log.outcome')}</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {sessions.data.map((s) => (
              <TableRow key={s.id}>
                <TableCell>{s.username}{s.clientIp ? <span className="text-muted-foreground"> · {s.clientIp}</span> : null}</TableCell>
                <TableCell className="font-mono text-xs">{s.remoteUser}@{s.hostName}</TableCell>
                <TableCell>{time(s.startedAt)}</TableCell>
                <TableCell>{s.endedAt ? time(s.endedAt) : t('ssh:log.active')}</TableCell>
                <TableCell className="max-w-64 truncate text-muted-foreground">{s.outcome ?? '—'}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </div>
    </section>
  )
}
