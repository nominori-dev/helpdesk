import { describe, expect, it } from 'vitest'
import {
  fingerprint, generateKey, IMPORT_ALGORITHM, importOpenSshKey, isUserAuthRequest, KEY_TYPE, sign, SIGN_ALGORITHM,
  UnsupportedKeyError,
} from './keys'

/** Throwaway test key made with `ssh-keygen -t ecdsa -b 256 -N "" -C fixture@test`; authorises nothing. */
const FIXTURE = `-----BEGIN OPENSSH PRIVATE KEY-----
b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAAaAAAABNlY2RzYS
1zaGEyLW5pc3RwMjU2AAAACG5pc3RwMjU2AAAAQQQQbdGe9DLkYCC7nYHDywFLoQjQRk2d
ZTpZOQrHJimZKuB1t4/1BIpay2SqdQlWe/Sg0SMDCM8M/ZDvHnScFSsQAAAAqBl4zuAZeM
7gAAAAE2VjZHNhLXNoYTItbmlzdHAyNTYAAAAIbmlzdHAyNTYAAABBBBBt0Z70MuRgILud
gcPLAUuhCNBGTZ1lOlk5CscmKZkq4HW3j/UEilrLZKp1CVZ79KDRIwMIzwz9kO8edJwVKx
AAAAAgGtOnAxBlJSNM7Ih1N/w6gBC81UnpkOFxhU3mkwB6wGAAAAAMZml4dHVyZUB0ZXN0
AQIDBA==
-----END OPENSSH PRIVATE KEY-----`
const FIXTURE_PUB = 'ecdsa-sha2-nistp256 AAAAE2VjZHNhLXNoYTItbmlzdHAyNTYAAAAIbmlzdHAyNTYAAABBBBBt0Z70MuRgILudgcPLAUuhCNBGTZ1lOlk5CscmKZkq4HW3j/UEilrLZKp1CVZ79KDRIwMIzwz9kO8edJwVKxA= fixture@test'
const ENCRYPTED = `-----BEGIN OPENSSH PRIVATE KEY-----
b3BlbnNzaC1rZXktdjEAAAAACmFlczI1Ni1jdHIAAAAGYmNyeXB0AAAAGAAAABD80YLtfD
k2YzLVKdWn8jHyAAAAGAAAAAEAAABoAAAAE2VjZHNhLXNoYTItbmlzdHAyNTYAAAAIbmlz
dHAyNTYAAABBBOTtUyccv1Tx7EX8EPwjcljB2j87mkFtDHxyrfTcA6QelRxHuxEcX9tmpI
mU612+s3yDCESy0IigptgWreUrxZcAAACgW6pbTwtVPpd6IV/Ib0tm/qDl9jPCiax07pSY
GEnBlW9a2G5d/eNbPXH1PUCaM7adfIT5ju8M1tC2pnWhfPO+G2euEaeGufxZH0OBWWqT/1
B9vGmUOZeagv/xxFVg7wL46QSD3kanoHOhhIahG3e4MV+WyAtJJ9/1g/+EWwQT5an+Zfru
OgknnFxhDahhSoYEM9l+nBkQqMY9yzvW2LW29Q==
-----END OPENSSH PRIVATE KEY-----`

const enc = new TextEncoder()
const u32 = (n: number) => new Uint8Array([n >>> 24, (n >>> 16) & 255, (n >>> 8) & 255, n & 255])
const str = (s: string | Uint8Array) => {
  const b = typeof s === 'string' ? enc.encode(s) : s
  return [...u32(b.length), ...b]
}
const blobOf = (line: string) => Uint8Array.from(atob(line.split(' ')[1]!), (c) => c.charCodeAt(0))
/** What an SSH client signs for public-key authentication (RFC 4252 §7). */
const userAuth = (user: string, line: string, method = 'publickey') => new Uint8Array([
  ...str(new Uint8Array(32).fill(7)), 50, ...str(user), ...str('ssh-connection'), ...str(method), 1, ...str(KEY_TYPE), ...str(blobOf(line)),
])

describe('ssh keys', () => {
  it('imports an OpenSSH key with the same public key and fingerprint as ssh-keygen', async () => {
    const key = await importOpenSshKey(FIXTURE)
    expect(key.publicKey).toBe(FIXTURE_PUB)
    expect(await fingerprint(key.publicKey)).toBe('SHA256:s34pKpt8xRNhozRWi23JSX2/5FAcE0UmKLnHQZE3C7o')
  })

  it('refuses encrypted keys and other text', async () => {
    await expect(importOpenSshKey(ENCRYPTED)).rejects.toThrow(UnsupportedKeyError)
    await expect(importOpenSshKey('hello')).rejects.toThrow(UnsupportedKeyError)
  })

  it('generates keys whose signatures verify against the OpenSSH public key', async () => {
    const key = await generateKey('me@browser')
    expect(key.publicKey).toMatch(/^ecdsa-sha2-nistp256 AAAA[\w+/=]+ me@browser$/)
    const point = blobOf(key.publicKey).slice(-65)
    const pub = await crypto.subtle.importKey('raw', point, IMPORT_ALGORITHM, false, ['verify'])
    const data = userAuth('deploy', key.publicKey)
    expect(await crypto.subtle.verify(SIGN_ALGORITHM, pub, await sign(key.privateKey, data), data)).toBe(true)
  })

  it('signs only authentication requests for its own key and the expected user', () => {
    expect(isUserAuthRequest(userAuth('deploy', FIXTURE_PUB), FIXTURE_PUB, 'deploy')).toBe(true)
    expect(isUserAuthRequest(userAuth('root', FIXTURE_PUB), FIXTURE_PUB, 'deploy')).toBe(false)
    expect(isUserAuthRequest(userAuth('deploy', FIXTURE_PUB, 'hostbased'), FIXTURE_PUB, 'deploy')).toBe(false)
    expect(isUserAuthRequest(enc.encode('anything else'), FIXTURE_PUB, 'deploy')).toBe(false)
  })
})
