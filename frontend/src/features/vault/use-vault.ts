import { useEffect, useSyncExternalStore } from 'react'
import { useMe } from '@/lib/session'
import { Vault, type VaultSnapshot } from './vault'

const vaults = new Map<string, Vault>()

/** The vault of [username] on this browser (one instance per user per page). */
export function vaultFor(username: string): Vault {
  let vault = vaults.get(username)
  if (!vault) {
    vault = new Vault(username)
    vaults.set(username, vault)
    void vault.load()
    // Leaving or closing the page drops the master key with the rest of the page memory; lock explicitly anyway
    // so a page restored from the back/forward cache comes back locked.
    window.addEventListener('pagehide', () => vault!.lock())
  }
  return vault
}

/** Locks every vault of this page, e.g. on sign-out. */
export function lockAllVaults() {
  vaults.forEach((v) => v.lock())
}

const LOADING: VaultSnapshot = { status: 'loading', entries: [] }
const noop = () => () => {}

/** The signed-in user's vault and its current state; null while the user is not known yet. */
export function useVault(): { vault: Vault | null; state: VaultSnapshot } {
  const username = useMe().data?.username
  const vault = username ? vaultFor(username) : null
  const state = useSyncExternalStore(vault?.subscribe ?? noop, vault?.getSnapshot ?? (() => LOADING))
  useEffect(() => {
    if (vault && state.status === 'loading') void vault.load()
  }, [vault, state.status])
  return { vault, state }
}
