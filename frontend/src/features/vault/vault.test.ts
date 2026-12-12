import 'fake-indexeddb/auto'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { Vault, VaultLockedError, WrongKeyError } from './vault'

const ITERATIONS = 1000 // fast for tests; production uses PBKDF2_ITERATIONS
let n = 0
const fresh = (idleMs?: number) => new Vault(`user-${++n}`, idleMs)

describe('browser vault', () => {
  afterEach(() => vi.useRealTimers())

  it('seals secrets so only the right passphrase opens them', async () => {
    const vault = fresh()
    await vault.load()
    expect(vault.getSnapshot().status).toBe('absent')
    await vault.createWithPassphrase('correct horse battery', ITERATIONS)
    const id = await vault.addSecret('telemetry-token', 'prod actuator', 's3cr3t-token', { sourceId: '4' })
    expect(await vault.secret(id)).toBe('s3cr3t-token')
    expect(vault.getSnapshot().entries).toMatchObject([{ id, label: 'prod actuator', info: { sourceId: '4' } }])
    expect(JSON.stringify(vault.getSnapshot())).not.toContain('s3cr3t')

    vault.lock()
    expect(vault.getSnapshot().status).toBe('locked')
    await expect(vault.secret(id)).rejects.toBeInstanceOf(VaultLockedError)
    await expect(vault.unlockWithPassphrase('wrong horse battery')).rejects.toBeInstanceOf(WrongKeyError)

    // A new page (new instance) sees the stored vault as locked and opens it with the passphrase.
    const reopened = new Vault(vault.username)
    await reopened.load()
    expect(reopened.getSnapshot().status).toBe('locked')
    await reopened.unlockWithPassphrase('correct horse battery')
    expect(await reopened.secret(id)).toBe('s3cr3t-token')
  })

  it('rejects short passphrases and a second vault', async () => {
    const vault = fresh()
    await expect(vault.createWithPassphrase('short', ITERATIONS)).rejects.toThrow()
    await vault.createWithPassphrase('long enough phrase', ITERATIONS)
    await expect(vault.createWithPassphrase('another long phrase', ITERATIONS)).rejects.toThrow()
  })

  it('keeps private keys wrapped and hands them out non-extractable', async () => {
    const vault = fresh()
    await vault.createWithPassphrase('long enough phrase', ITERATIONS)
    const pair = (await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify'])) as CryptoKeyPair
    const id = await vault.addPrivateKey('ssh-key', 'laptop', pair.privateKey, { type: 'ecdsa-sha2-nistp256' })
    const key = await vault.privateKey(id, { name: 'ECDSA', namedCurve: 'P-256' })
    expect(key.extractable).toBe(false)
    const data = new TextEncoder().encode('challenge')
    const sig = await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, key, data)
    expect(await crypto.subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, pair.publicKey, sig, data)).toBe(true)
  })

  it('locks itself after the idle time and tells listeners', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
    const vault = fresh(1000)
    await vault.createWithPassphrase('long enough phrase', ITERATIONS)
    const onLock = vi.fn()
    vault.onLock(onLock)
    vi.advanceTimersByTime(1001)
    expect(onLock).toHaveBeenCalledOnce()
    await vi.waitFor(() => expect(vault.getSnapshot().status).toBe('locked'))
  })

  it('destroying removes every entry', async () => {
    const vault = fresh()
    await vault.createWithPassphrase('long enough phrase', ITERATIONS)
    await vault.addSecret('telemetry-token', 'x', 'y')
    await vault.destroy()
    expect(vault.getSnapshot()).toMatchObject({ status: 'absent', entries: [] })
    const again = new Vault(vault.username)
    await again.load()
    expect(again.getSnapshot().status).toBe('absent')
  })
})
