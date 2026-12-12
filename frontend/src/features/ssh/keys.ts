/**
 * Browser-held SSH keys (ADR-0009). Keys are ECDSA P-256 (`ecdsa-sha2-nistp256`): WebCrypto can create and sign
 * with them everywhere, and OpenSSH accepts them. The private key is only ever wrapped into the vault; signing
 * uses a non-extractable copy.
 */

export const KEY_TYPE = 'ecdsa-sha2-nistp256'
const CURVE = 'nistp256'
export const SIGN_ALGORITHM: EcdsaParams = { name: 'ECDSA', hash: 'SHA-256' }
export const IMPORT_ALGORITHM: EcKeyImportParams = { name: 'ECDSA', namedCurve: 'P-256' }

// --- SSH wire format ------------------------------------------------------------------------------------------

const enc = new TextEncoder()
const dec = new TextDecoder()

function u32(n: number): Uint8Array {
  return new Uint8Array([n >>> 24, (n >>> 16) & 255, (n >>> 8) & 255, n & 255])
}

function sshString(bytes: Uint8Array | string): Uint8Array {
  const b = typeof bytes === 'string' ? enc.encode(bytes) : bytes
  return concat(u32(b.length), b)
}

function concat(...parts: Uint8Array[]): Uint8Array<ArrayBuffer> {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0))
  let o = 0
  for (const p of parts) { out.set(p, o); o += p.length }
  return out
}

/** Sequential reader of SSH wire data; throws on truncated input. */
class Reader {
  private o = 0
  constructor(private readonly b: Uint8Array) {}
  get done() { return this.o >= this.b.length }
  byte(): number {
    if (this.o >= this.b.length) throw new Error('truncated')
    return this.b[this.o++]!
  }
  u32(): number {
    if (this.o + 4 > this.b.length) throw new Error('truncated')
    const v = new DataView(this.b.buffer, this.b.byteOffset, this.b.byteLength).getUint32(this.o)
    this.o += 4
    return v
  }
  bytes(): Uint8Array {
    const n = this.u32()
    if (this.o + n > this.b.length) throw new Error('truncated')
    const v = this.b.subarray(this.o, this.o + n)
    this.o += n
    return v
  }
  text(): string { return dec.decode(this.bytes()) }
  raw(n: number): Uint8Array {
    if (this.o + n > this.b.length) throw new Error('truncated')
    const v = this.b.subarray(this.o, this.o + n)
    this.o += n
    return v
  }
}

const b64 = (b: Uint8Array) => btoa(String.fromCharCode(...b))
const unb64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0))
const b64url = (b: Uint8Array) => b64(b).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
const equal = (a: Uint8Array, b: Uint8Array) => a.length === b.length && a.every((v, i) => v === b[i])

// --- public keys ----------------------------------------------------------------------------------------------

/** SSH public key blob of an uncompressed P-256 point (65 bytes). */
function publicBlob(point: Uint8Array): Uint8Array {
  return concat(sshString(KEY_TYPE), sshString(CURVE), sshString(point))
}

/** `ecdsa-sha2-nistp256 AAAA… comment`, as pasted into `authorized_keys`. */
export function openSshPublicKey(point: Uint8Array, comment = ''): string {
  return `${KEY_TYPE} ${b64(publicBlob(point))}${comment ? ` ${comment}` : ''}`
}

/** `SHA256:…` fingerprint, as `ssh-keygen -l` prints it. */
export async function fingerprint(publicKeyLine: string): Promise<string> {
  const blob = unb64(publicKeyLine.trim().split(/\s+/)[1] ?? '')
  const hash = new Uint8Array(await crypto.subtle.digest('SHA-256', blob))
  return `SHA256:${b64(hash).replace(/=+$/, '')}`
}

// --- generate and import --------------------------------------------------------------------------------------

export interface NewKey {
  /** Extractable, only to be wrapped into the vault; do not keep it around. */
  privateKey: CryptoKey
  publicKey: string
}

export async function generateKey(comment: string): Promise<NewKey> {
  const pair = await crypto.subtle.generateKey(IMPORT_ALGORITHM, true, ['sign', 'verify'])
  const point = new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey))
  return { privateKey: pair.privateKey, publicKey: openSshPublicKey(point, comment) }
}

export class UnsupportedKeyError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'UnsupportedKeyError'
  }
}

/**
 * Reads an unencrypted OpenSSH (`BEGIN OPENSSH PRIVATE KEY`) ECDSA P-256 key. Encrypted keys and other types are
 * refused with [UnsupportedKeyError].
 */
export async function importOpenSshKey(pem: string): Promise<NewKey> {
  const body = pem.match(/-----BEGIN OPENSSH PRIVATE KEY-----([\s\S]*?)-----END OPENSSH PRIVATE KEY-----/)?.[1]
  if (!body) throw new UnsupportedKeyError('not an OpenSSH private key')
  const r = new Reader(unb64(body.replace(/\s+/g, '')))
  if (dec.decode(r.raw(15)) !== 'openssh-key-v1\0') throw new UnsupportedKeyError('not an OpenSSH private key')
  const cipher = r.text()
  r.text() // kdf name
  r.bytes() // kdf options
  if (cipher !== 'none') throw new UnsupportedKeyError('encrypted')
  if (r.u32() !== 1) throw new UnsupportedKeyError('more than one key')
  r.bytes() // public key blob, repeated in the private section
  const p = new Reader(r.bytes())
  if (p.u32() !== p.u32()) throw new UnsupportedKeyError('corrupt key')
  const type = p.text()
  if (type !== KEY_TYPE) throw new UnsupportedKeyError(type)
  if (p.text() !== CURVE) throw new UnsupportedKeyError('curve')
  const point = p.bytes()
  const d = p.bytes()
  const comment = p.text()
  if (point.length !== 65 || point[0] !== 4) throw new UnsupportedKeyError('corrupt key')
  const scalar = d.length > 32 ? d.subarray(d.length - 32) : concat(new Uint8Array(32 - d.length), d)
  const privateKey = await crypto.subtle.importKey('jwk', {
    kty: 'EC', crv: 'P-256', d: b64url(scalar), x: b64url(point.subarray(1, 33)), y: b64url(point.subarray(33, 65)),
  }, IMPORT_ALGORITHM, true, ['sign'])
  return { privateKey, publicKey: openSshPublicKey(point, comment) }
}

// --- signing --------------------------------------------------------------------------------------------------

/**
 * Checks that [data] is what an SSH client signs for public-key authentication (RFC 4252 §7) with this key and
 * remote user, so the backend cannot use the browser to sign anything else.
 */
export function isUserAuthRequest(data: Uint8Array, publicKeyLine: string, remoteUser: string): boolean {
  try {
    const r = new Reader(data)
    r.bytes() // session id
    if (r.byte() !== 50) return false // SSH_MSG_USERAUTH_REQUEST
    if (r.text() !== remoteUser || r.text() !== 'ssh-connection' || r.text() !== 'publickey') return false
    if (r.byte() !== 1) return false
    if (r.text() !== KEY_TYPE) return false
    const blob = r.bytes()
    return r.done && equal(blob, unb64(publicKeyLine.trim().split(/\s+/)[1] ?? ''))
  } catch {
    return false
  }
}

/** Signs with a non-extractable key; returns the raw `r || s` WebCrypto signature (the server re-encodes it). */
export async function sign(key: CryptoKey, data: Uint8Array<ArrayBuffer>): Promise<Uint8Array<ArrayBuffer>> {
  return new Uint8Array(await crypto.subtle.sign(SIGN_ALGORITHM, key, data))
}

export const base64 = { encode: b64, decode: unb64 }
