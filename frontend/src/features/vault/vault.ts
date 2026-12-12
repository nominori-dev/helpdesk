import {
  masterKeyFromPassphrase, masterKeyFromPrf, open, PBKDF2_ITERATIONS, randomBytes, seal, type Sealed,
  unwrapPrivateKey, wrapPrivateKey,
} from './crypto'
import { type EntryKind, type UnlockMethod, type VaultEntry, VaultDb, type VaultMeta } from './db'
import { createVaultPasskey, evaluate } from './passkey'

/** absent: no vault on this browser yet; locked: stored, key not in memory; unlocked: usable. */
export type VaultStatus = 'loading' | 'absent' | 'locked' | 'unlocked'

export interface VaultSnapshot {
  status: VaultStatus
  method?: UnlockMethod
  entries: Omit<VaultEntry, 'sealed'>[]
}

const CHECK = 'helpdesk-vault-check'
/** Lock after this long without vault use. */
export const IDLE_LOCK_MS = 15 * 60 * 1000

/**
 * Per-browser, per-user store of secrets for external systems (ADR-0007): telemetry tokens and SSH keys. The
 * server never sees them at rest. Entries are sealed with a non-extractable master key derived from a passkey
 * (PRF) or a passphrase; the key exists only in memory while unlocked and is dropped on lock, after
 * [IDLE_LOCK_MS] without use, and when the page is hidden for good.
 */
export class Vault {
  private readonly db: VaultDb
  private master?: CryptoKey
  private snapshot: VaultSnapshot = { status: 'loading', entries: [] }
  private readonly listeners = new Set<() => void>()
  private idleTimer?: ReturnType<typeof setTimeout>

  constructor(readonly username: string, private readonly idleMs = IDLE_LOCK_MS) {
    this.db = new VaultDb(`helpdesk-vault:${username}`)
  }

  // --- state -------------------------------------------------------------------------------------------------

  subscribe = (listener: () => void) => {
    this.listeners.add(listener)
    return () => { this.listeners.delete(listener) }
  }

  getSnapshot = () => this.snapshot

  async load(): Promise<void> {
    const meta = await this.db.meta()
    await this.publish(meta ? (this.master ? 'unlocked' : 'locked') : 'absent', meta?.method)
  }

  private async publish(status: VaultStatus, method?: UnlockMethod) {
    const entries = status === 'absent' ? [] : (await this.db.entries())
      .map(({ sealed: _sealed, ...rest }) => rest)
      .sort((a, b) => a.createdAt.localeCompare(b.createdAt))
    this.snapshot = { status, method, entries }
    this.listeners.forEach((l) => l())
  }

  // --- set up, unlock, lock -----------------------------------------------------------------------------------

  async createWithPasskey(): Promise<void> {
    const salt = randomBytes(32)
    const { credentialId, prfSalt, prfOutput } = await createVaultPasskey(this.username)
    const master = await masterKeyFromPrf(prfOutput, salt)
    await this.create({ method: 'passkey', salt, credentialId, prfSalt }, master)
  }

  async createWithPassphrase(passphrase: string, iterations = PBKDF2_ITERATIONS): Promise<void> {
    if (passphrase.length < 12) throw new Error('The passphrase must have at least 12 characters')
    const salt = randomBytes(32)
    const master = await masterKeyFromPassphrase(passphrase, salt, iterations)
    await this.create({ method: 'passphrase', salt, iterations }, master)
  }

  private async create(meta: Omit<VaultMeta, 'version' | 'check' | 'createdAt'>, master: CryptoKey) {
    if (await this.db.meta()) throw new Error('A vault already exists on this browser')
    await this.db.saveMeta({ ...meta, version: 1, check: await seal(master, CHECK), createdAt: new Date().toISOString() })
    this.unlocked(master)
    await this.publish('unlocked', meta.method)
  }

  async unlockWithPasskey(): Promise<void> {
    const meta = await this.requireMeta('passkey')
    const output = await evaluate(meta.credentialId!, meta.prfSalt!)
    await this.unlockWith(meta, await masterKeyFromPrf(output, meta.salt))
  }

  async unlockWithPassphrase(passphrase: string): Promise<void> {
    const meta = await this.requireMeta('passphrase')
    await this.unlockWith(meta, await masterKeyFromPassphrase(passphrase, meta.salt, meta.iterations ?? PBKDF2_ITERATIONS))
  }

  private async unlockWith(meta: VaultMeta, master: CryptoKey) {
    try {
      if ((await open(master, meta.check)) !== CHECK) throw new Error()
    } catch {
      throw new WrongKeyError()
    }
    this.unlocked(master)
    await this.publish('unlocked', meta.method)
  }

  private async requireMeta(method: UnlockMethod): Promise<VaultMeta> {
    const meta = await this.db.meta()
    if (!meta) throw new Error('No vault on this browser')
    if (meta.method !== method) throw new Error(`This vault is unlocked with a ${meta.method}`)
    return meta
  }

  private unlocked(master: CryptoKey) {
    this.master = master
    this.touch()
  }

  /** Forgets the master key and every key derived from it. */
  lock(): void {
    if (!this.master) return
    this.master = undefined
    clearTimeout(this.idleTimer)
    this.snapshot = { ...this.snapshot, status: 'locked' }
    this.listeners.forEach((l) => l())
    this.lockHandlers.forEach((h) => h())
  }

  private readonly lockHandlers = new Set<() => void>()

  /** Runs [handler] when the vault locks (e.g. to close sessions that use its secrets). */
  onLock(handler: () => void): () => void {
    this.lockHandlers.add(handler)
    return () => { this.lockHandlers.delete(handler) }
  }

  /** Deletes the vault and everything in it from this browser. */
  async destroy(): Promise<void> {
    this.lock()
    await this.db.destroy()
    await this.publish('absent')
  }

  private touch() {
    clearTimeout(this.idleTimer)
    this.idleTimer = setTimeout(() => this.lock(), this.idleMs)
  }

  private key(): CryptoKey {
    if (!this.master) throw new VaultLockedError()
    this.touch()
    return this.master
  }

  // --- secrets ------------------------------------------------------------------------------------------------

  /** Stores a text secret (e.g. a telemetry token). */
  async addSecret(kind: EntryKind, label: string, value: string, info: Record<string, string> = {}): Promise<string> {
    const id = crypto.randomUUID()
    await this.save({ id, kind, label, info, sealed: await seal(this.key(), value, id), createdAt: new Date().toISOString() })
    return id
  }

  /** The text secret of entry [id]. */
  async secret(id: string): Promise<string> {
    return open(this.key(), (await this.entry(id)).sealed, id)
  }

  /** Stores a private key encrypted; [key] must be extractable and should be dropped by the caller afterwards. */
  async addPrivateKey(kind: EntryKind, label: string, key: CryptoKey, info: Record<string, string> = {}): Promise<string> {
    const id = crypto.randomUUID()
    const sealed = await wrapPrivateKey(this.key(), key, id)
    await this.save({ id, kind, label, info, sealed, createdAt: new Date().toISOString() })
    return id
  }

  /** The private key of entry [id], as a non-extractable signing key. */
  async privateKey(id: string, algorithm: EcKeyImportParams | RsaHashedImportParams | Algorithm): Promise<CryptoKey> {
    return unwrapPrivateKey(this.key(), (await this.entry(id)).sealed, algorithm, id)
  }

  async remove(id: string): Promise<void> {
    await this.db.remove(id)
    await this.publish(this.snapshot.status, this.snapshot.method)
  }

  private async save(entry: VaultEntry) {
    await this.db.put(entry)
    await this.publish(this.snapshot.status, this.snapshot.method)
  }

  private async entry(id: string): Promise<VaultEntry & { sealed: Sealed }> {
    const found = (await this.db.entries()).find((e) => e.id === id)
    if (!found) throw new Error('Vault entry not found')
    return found
  }
}

export class VaultLockedError extends Error {
  constructor() {
    super('The vault is locked')
  }
}

export class WrongKeyError extends Error {
  constructor() {
    super('Wrong passphrase or passkey')
  }
}
