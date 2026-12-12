import { randomBytes } from './crypto'

/**
 * A passkey used only to unlock the vault (ADR-0007), through the WebAuthn PRF extension: the authenticator turns
 * a fixed input into 32 secret bytes that only it can reproduce, after user verification. Nothing is sent to the
 * server, so the challenge is random and not verified; the passkey is never used to sign in.
 */

interface PrfResults {
  prf?: { enabled?: boolean; results?: { first?: BufferSource } }
}

export class PrfUnsupportedError extends Error {
  constructor() {
    super('This browser or authenticator does not support the passkey PRF extension')
  }
}

/** False when WebAuthn is missing; true does not yet prove PRF support (that is only known after creation). */
export function passkeysAvailable(): boolean {
  return typeof window !== 'undefined' && typeof window.PublicKeyCredential === 'function' && !!navigator.credentials
}

/** Best-effort check whether the browser announces PRF support (Chromium/WebKit with getClientCapabilities). */
export async function prfAnnounced(): Promise<boolean | undefined> {
  const pkc = window.PublicKeyCredential as unknown as { getClientCapabilities?: () => Promise<Record<string, boolean>> }
  if (!passkeysAvailable() || !pkc.getClientCapabilities) return undefined
  try {
    return (await pkc.getClientCapabilities())['extension:prf']
  } catch {
    return undefined
  }
}

/** Creates the vault passkey and returns its id, the PRF input and the PRF output. */
export async function createVaultPasskey(username: string): Promise<{
  credentialId: Uint8Array<ArrayBuffer>
  prfSalt: Uint8Array<ArrayBuffer>
  prfOutput: BufferSource
}> {
  const prfSalt = randomBytes(32)
  const credential = (await navigator.credentials.create({
    publicKey: {
      challenge: randomBytes(32),
      rp: { name: 'Helpdesk vault', id: location.hostname },
      user: { id: randomBytes(16), name: `${username} (helpdesk vault)`, displayName: `Helpdesk vault: ${username}` },
      pubKeyCredParams: [{ type: 'public-key', alg: -7 }, { type: 'public-key', alg: -257 }],
      authenticatorSelection: { residentKey: 'preferred', userVerification: 'required' },
      extensions: { prf: { eval: { first: prfSalt } } } as AuthenticationExtensionsClientInputs,
    },
  })) as PublicKeyCredential | null
  if (!credential) throw new PrfUnsupportedError()
  const credentialId = new Uint8Array(credential.rawId)
  const ext = credential.getClientExtensionResults() as PrfResults
  if (ext.prf?.enabled === false) throw new PrfUnsupportedError()
  // Some authenticators evaluate PRF only on assertion, not on creation.
  const prfOutput = ext.prf?.results?.first ?? (await evaluate(credentialId, prfSalt))
  return { credentialId, prfSalt, prfOutput }
}

/** Asks the authenticator for the PRF output of the vault passkey (prompts for user verification). */
export async function evaluate(credentialId: Uint8Array<ArrayBuffer>, prfSalt: Uint8Array<ArrayBuffer>): Promise<BufferSource> {
  const assertion = (await navigator.credentials.get({
    publicKey: {
      challenge: randomBytes(32),
      rpId: location.hostname,
      allowCredentials: [{ type: 'public-key', id: credentialId }],
      userVerification: 'required',
      extensions: { prf: { eval: { first: prfSalt } } } as AuthenticationExtensionsClientInputs,
    },
  })) as PublicKeyCredential | null
  const first = (assertion?.getClientExtensionResults() as PrfResults | undefined)?.prf?.results?.first
  if (!first) throw new PrfUnsupportedError()
  return first
}
