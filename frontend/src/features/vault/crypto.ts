/**
 * Key derivation and encryption of the browser vault (ADR-0007). The master key is AES-GCM 256 and never
 * extractable: page scripts can use it while the vault is unlocked, but never read its bytes.
 */

const enc = new TextEncoder()
const dec = new TextDecoder()

/** PBKDF2 iterations for the passphrase fallback (OWASP 2023 recommendation for SHA-256). */
export const PBKDF2_ITERATIONS = 600_000

/** Usages of the master key: encrypt values, wrap private keys. */
const MASTER_USAGES: KeyUsage[] = ['encrypt', 'decrypt', 'wrapKey', 'unwrapKey']

export function randomBytes(n: number): Uint8Array<ArrayBuffer> {
  return crypto.getRandomValues(new Uint8Array(n))
}

/** Master key from the output of the passkey's PRF extension (HKDF-SHA256 with a per-vault salt). */
export async function masterKeyFromPrf(prfOutput: BufferSource, salt: Uint8Array<ArrayBuffer>): Promise<CryptoKey> {
  const ikm = await crypto.subtle.importKey('raw', prfOutput, 'HKDF', false, ['deriveKey'])
  return crypto.subtle.deriveKey(
    { name: 'HKDF', hash: 'SHA-256', salt, info: enc.encode('helpdesk-vault-v1') },
    ikm, { name: 'AES-GCM', length: 256 }, false, MASTER_USAGES,
  )
}

/** Master key from a passphrase (PBKDF2-SHA256), for browsers without passkey PRF support. */
export async function masterKeyFromPassphrase(
  passphrase: string, salt: Uint8Array<ArrayBuffer>, iterations = PBKDF2_ITERATIONS,
): Promise<CryptoKey> {
  const base = await crypto.subtle.importKey('raw', enc.encode(passphrase.normalize('NFKC')), 'PBKDF2', false, ['deriveKey'])
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', hash: 'SHA-256', salt, iterations },
    base, { name: 'AES-GCM', length: 256 }, false, MASTER_USAGES,
  )
}

/** AES-GCM ciphertext with its 12-byte IV. */
export interface Sealed {
  iv: Uint8Array<ArrayBuffer>
  data: ArrayBuffer
}

export async function seal(key: CryptoKey, plain: string, aad?: string): Promise<Sealed> {
  const iv = randomBytes(12)
  const data = await crypto.subtle.encrypt(gcm(iv, aad), key, enc.encode(plain))
  return { iv, data }
}

/** Throws (OperationError) when the key is wrong or the record was tampered with. */
export async function open(key: CryptoKey, sealed: Sealed, aad?: string): Promise<string> {
  return dec.decode(await crypto.subtle.decrypt(gcm(sealed.iv, aad), key, sealed.data))
}

/** Encrypts an (extractable) private key under the master key, in PKCS#8 form. */
export async function wrapPrivateKey(master: CryptoKey, key: CryptoKey, aad?: string): Promise<Sealed> {
  const iv = randomBytes(12)
  const data = await crypto.subtle.wrapKey('pkcs8', key, master, gcm(iv, aad))
  return { iv, data }
}

/** Decrypts a wrapped private key as a **non-extractable** signing key. */
export async function unwrapPrivateKey(
  master: CryptoKey, sealed: Sealed, algorithm: EcKeyImportParams | RsaHashedImportParams | Algorithm, aad?: string,
): Promise<CryptoKey> {
  return crypto.subtle.unwrapKey('pkcs8', sealed.data, master, gcm(sealed.iv, aad), algorithm, false, ['sign'])
}

function gcm(iv: Uint8Array<ArrayBuffer>, aad?: string): AesGcmParams {
  return aad === undefined ? { name: 'AES-GCM', iv } : { name: 'AES-GCM', iv, additionalData: enc.encode(aad) }
}
