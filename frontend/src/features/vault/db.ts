import type { Sealed } from './crypto'

/** How the vault is unlocked. */
export type UnlockMethod = 'passkey' | 'passphrase'

/** The single settings record of a vault. */
export interface VaultMeta {
  version: 1
  method: UnlockMethod
  /** HKDF salt (passkey) or PBKDF2 salt (passphrase). */
  salt: Uint8Array<ArrayBuffer>
  /** PBKDF2 iterations (passphrase only). */
  iterations?: number
  /** Passkey credential id and the PRF input it is evaluated with (passkey only). */
  credentialId?: Uint8Array<ArrayBuffer>
  prfSalt?: Uint8Array<ArrayBuffer>
  /** A known value sealed with the master key: proves a passphrase/passkey right before anything is decrypted. */
  check: Sealed
  createdAt: string
}

/** Kinds of secrets the vault keeps. */
export type EntryKind = 'telemetry-token' | 'ssh-key'

/** One stored secret. Only [sealed] is secret; the rest is shown in lists. */
export interface VaultEntry {
  id: string
  kind: EntryKind
  label: string
  /** Free, non-secret details (SSH: key type and OpenSSH public key; telemetry: source id). */
  info: Record<string, string>
  sealed: Sealed
  createdAt: string
}

const META = 'meta'
const ENTRIES = 'entries'

/** IndexedDB access for one user's vault. Each helpdesk user signed in on this browser gets their own database. */
export class VaultDb {
  constructor(private readonly name: string) {}

  private db?: Promise<IDBDatabase>

  private open(): Promise<IDBDatabase> {
    this.db ??= new Promise((resolve, reject) => {
      const req = indexedDB.open(this.name, 1)
      req.onupgradeneeded = () => {
        req.result.createObjectStore(META)
        req.result.createObjectStore(ENTRIES, { keyPath: 'id' })
      }
      req.onsuccess = () => resolve(req.result)
      req.onerror = () => reject(req.error)
    })
    return this.db
  }

  private async run<T>(store: string, mode: IDBTransactionMode, op: (s: IDBObjectStore) => IDBRequest<T>): Promise<T> {
    const db = await this.open()
    return new Promise((resolve, reject) => {
      const req = op(db.transaction(store, mode).objectStore(store))
      req.onsuccess = () => resolve(req.result)
      req.onerror = () => reject(req.error)
    })
  }

  meta(): Promise<VaultMeta | undefined> {
    return this.run(META, 'readonly', (s) => s.get('vault') as IDBRequest<VaultMeta | undefined>)
  }

  async saveMeta(meta: VaultMeta): Promise<void> {
    await this.run(META, 'readwrite', (s) => s.put(meta, 'vault'))
  }

  entries(): Promise<VaultEntry[]> {
    return this.run(ENTRIES, 'readonly', (s) => s.getAll() as IDBRequest<VaultEntry[]>)
  }

  async put(entry: VaultEntry): Promise<void> {
    await this.run(ENTRIES, 'readwrite', (s) => s.put(entry))
  }

  async remove(id: string): Promise<void> {
    await this.run(ENTRIES, 'readwrite', (s) => s.delete(id))
  }

  /** Deletes the whole database: every secret in it is gone for good. */
  async destroy(): Promise<void> {
    const db = await this.db
    db?.close()
    this.db = undefined
    await new Promise<void>((resolve, reject) => {
      const req = indexedDB.deleteDatabase(this.name)
      req.onsuccess = () => resolve()
      req.onerror = () => reject(req.error)
      req.onblocked = () => resolve()
    })
  }
}
