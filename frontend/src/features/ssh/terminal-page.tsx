import '@xterm/xterm/css/xterm.css'
import { Link } from '@tanstack/react-router'
import { FitAddon } from '@xterm/addon-fit'
import { WebLinksAddon } from '@xterm/addon-web-links'
import { Terminal } from '@xterm/xterm'
import { ArrowLeft, Loader2, Plug, ShieldQuestion, Unplug } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { useVault } from '@/features/vault/use-vault'
import { VaultGate } from '@/features/vault/vault-gate'
import { errorMessage } from '@/lib/api/errors'
import type { SshHostDto } from '@/lib/api/generated/model'
import { sshTicket, useSshList } from '@/lib/api/generated/ssh/ssh'
import { cn } from '@/lib/utils'
import { TerminalConnection, type TerminalState } from './connection'
import { IMPORT_ALGORITHM } from './keys'

/** Web terminal to one configured host; the key stays in the browser vault (ADR-0009). */
export function SshTerminalPage({ id }: { id: number }) {
  const { t } = useTranslation(['ssh', 'common'])
  const hosts = useSshList()
  const host = hosts.data?.find((h) => h.id === id)
  if (hosts.isPending) return <Skeleton className="h-96 w-full rounded-xl" />
  if (!host) return <p className="text-muted-foreground">{t('ssh:terminal.notFound')}</p>
  return (
    <>
      <div className="mb-4 flex items-center gap-3">
        <Button asChild size="icon" variant="ghost" aria-label={t('common:actions.back')}>
          <Link to="/ssh"><ArrowLeft /></Link>
        </Button>
        <div className="min-w-0">
          <h1 className="truncate text-xl font-semibold">{host.name}</h1>
          <p className="truncate font-mono text-[13px] text-muted-foreground">{host.host}{host.port !== 22 ? `:${host.port}` : ''}</p>
        </div>
      </div>
      <VaultGate purpose={t('ssh:vaultPurpose')}>
        <TerminalView host={host} />
      </VaultGate>
    </>
  )
}

type HostKeyPrompt = { fingerprint: string; keyType: string; resolve: (accept: boolean) => void }

function TerminalView({ host }: { host: SshHostDto }) {
  const { t } = useTranslation(['ssh', 'common'])
  const { vault, state } = useVault()
  const keys = state.entries.filter((e) => e.kind === 'ssh-key')
  const [keyId, setKeyId] = useState(keys[0]?.id ?? '')
  const [user, setUser] = useState(host.defaultUser)
  const [status, setStatus] = useState<TerminalState | 'idle'>('idle')
  const [prompt, setPrompt] = useState<HostKeyPrompt | null>(null)
  const container = useRef<HTMLDivElement>(null)
  const term = useRef<Terminal | null>(null)
  const fit = useRef<FitAddon | null>(null)
  const conn = useRef<TerminalConnection | null>(null)

  useEffect(() => { if (!keyId && keys[0]) setKeyId(keys[0].id) }, [keys, keyId])

  useEffect(() => {
    const terminal = new Terminal({
      cursorBlink: true, fontSize: 13, scrollback: 5000,
      fontFamily: 'ui-monospace, SFMono-Regular, Menlo, Consolas, monospace',
      theme: { background: '#0a0a0a' },
    })
    const fitAddon = new FitAddon()
    terminal.loadAddon(fitAddon)
    terminal.loadAddon(new WebLinksAddon((_, uri) => window.open(uri, '_blank', 'noopener,noreferrer')))
    terminal.open(container.current!)
    fitAddon.fit()
    terminal.onData((d) => conn.current?.write(d))
    terminal.onResize(({ cols, rows }) => conn.current?.resize(cols, rows))
    const observer = new ResizeObserver(() => fitAddon.fit())
    observer.observe(container.current!)
    term.current = terminal
    fit.current = fitAddon
    return () => {
      observer.disconnect()
      conn.current?.close()
      terminal.dispose()
    }
  }, [])

  const disconnect = useCallback(() => conn.current?.close(), [])
  useEffect(() => vault?.onLock(disconnect), [vault, disconnect])

  const connect = async () => {
    const entry = keys.find((k) => k.id === keyId)
    const terminal = term.current
    const publicKey = entry?.info.publicKey
    if (!vault || !entry || !publicKey || !terminal) return
    setStatus('connecting')
    try {
      const key = await vault.privateKey(entry.id, IMPORT_ALGORITHM)
      const remoteUser = user.trim() || host.defaultUser
      const { ticket } = await sshTicket({ hostId: host.id, user: remoteUser, publicKey, cols: terminal.cols, rows: terminal.rows })
      terminal.reset()
      const connection = new TerminalConnection(key, publicKey, remoteUser, {
        onState: (s, reason) => {
          setStatus(s)
          if (s === 'open') terminal.focus()
          if (s === 'closed') {
            terminal.write(`\r\n\x1b[2m${t('ssh:terminal.closed', { reason: reason || t('ssh:terminal.disconnected') })}\x1b[0m\r\n`)
            if (conn.current === connection) conn.current = null
          }
        },
        onOutput: (bytes) => terminal.write(bytes),
        onHostKey: (fingerprint, keyType) => new Promise((resolve) => setPrompt({ fingerprint, keyType, resolve })),
      })
      conn.current = connection
      connection.open(ticket)
    } catch (e) {
      setStatus('idle')
      toast.error(errorMessage(e, t('common:state.error')))
    }
  }

  const answer = (accept: boolean) => {
    prompt?.resolve(accept)
    setPrompt(null)
  }

  const active = status === 'connecting' || status === 'authenticating' || status === 'open'

  return (
    <div className="grid gap-3">
      <div className="flex flex-wrap items-center gap-2 rounded-xl border bg-card p-3">
        <Badge variant="outline" className={cn(status === 'open' && 'text-status-success', status === 'closed' && 'text-muted-foreground')}>
          {(status === 'connecting' || status === 'authenticating') && <Loader2 className="animate-spin" />}
          {t(`ssh:terminal.state.${status}`)}
        </Badge>
        <div className="ml-auto flex flex-wrap items-center gap-2">
          <Input className="h-8 w-36 font-mono" value={user} disabled={active} onChange={(e) => setUser(e.target.value)} aria-label={t('ssh:terminal.user')} />
          <Select value={keyId} onValueChange={setKeyId} disabled={active || keys.length === 0}>
            <SelectTrigger className="h-8 w-56" aria-label={t('ssh:terminal.key')}><SelectValue placeholder={t('ssh:terminal.noKeys')} /></SelectTrigger>
            <SelectContent>{keys.map((k) => <SelectItem key={k.id} value={k.id}>{k.label}</SelectItem>)}</SelectContent>
          </Select>
          {active ? (
            <Button size="sm" variant="outline" onClick={disconnect}><Unplug />{t('ssh:terminal.disconnect')}</Button>
          ) : (
            <Button size="sm" disabled={!keyId} onClick={() => void connect()}><Plug />{t('ssh:terminal.connect')}</Button>
          )}
        </div>
      </div>
      {keys.length === 0 && (
        <p className="rounded-lg border border-dashed p-3 text-[13px] text-muted-foreground">
          {t('ssh:terminal.noKeysHint')} <Link to="/ssh" className="underline underline-offset-2">{t('ssh:terminal.manageKeys')}</Link>
        </p>
      )}
      <div className="h-[60vh] min-h-80 overflow-hidden rounded-xl border bg-[#0a0a0a] p-2">
        <div ref={container} className="size-full" />
      </div>
      <p className="text-xs text-muted-foreground">{t('ssh:terminal.privacy')}</p>
      <Dialog open={prompt !== null} onOpenChange={(o) => { if (!o) answer(false) }}>
        <DialogContent onInteractOutside={(e) => e.preventDefault()}>
          <DialogHeader>
            <div className="mb-2 grid size-10 place-items-center rounded-full border bg-muted/50"><ShieldQuestion className="size-4" /></div>
            <DialogTitle>{t('ssh:hostKey.title')}</DialogTitle>
            <DialogDescription>{t('ssh:hostKey.description', { host: host.host })}</DialogDescription>
          </DialogHeader>
          <div className="grid gap-1">
            <p className="text-xs text-muted-foreground">{prompt?.keyType}</p>
            <code className="break-all rounded-md bg-muted px-2 py-1.5 text-xs">{prompt?.fingerprint}</code>
            <p className="text-xs text-muted-foreground">{t('ssh:hostKey.verify')}</p>
          </div>
          <DialogFooter>
            <Button variant="ghost" onClick={() => answer(false)}>{t('ssh:hostKey.reject')}</Button>
            <Button onClick={() => answer(true)}>{t('ssh:hostKey.accept')}</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  )
}
