# 0007. Secrets for servers and applications live in a browser vault

- Status: Proposed
- Date: 2026-12-12

## Context

Two planned features reach into the operator's own infrastructure: live telemetry needs tokens for application
endpoints (Actuator, Prometheus), and the web SSH client needs private keys. Stored in the database next to the
connection tokens (encrypted with `HELPDESK_SECRET_KEY`), they would be exposed by any of these:
- a stolen Helpdesk password;
- a database dump plus the secret key;
- a compromised backend.

Any of them would then give access to production servers.

## Decision

These secrets are kept **only in the user's browser**, in a per-user IndexedDB database: the **browser vault**
(`frontend/src/features/vault`).

- Every entry is sealed with AES-GCM 256 under a **non-extractable master key** that exists only in page memory
  while the vault is unlocked. The entry id is bound as additional data.
- The master key comes from:
  - a **passkey**, through the WebAuthn **PRF** extension and HKDF. The passkey is used for nothing else, and the
    server takes no part.
  - or, where PRF is unsupported, a **passphrase** (PBKDF2-SHA256, 600,000 iterations), at least 12 characters.
- Private keys are stored **wrapped** (PKCS#8 under the master key). When unlocked, they are unwrapped as
  **non-extractable** signing keys, so even script running in the page cannot read the key bytes.
- The vault locks after 15 minutes without use, on `pagehide` and on sign-out.
- The admin frontend's CSP forbids inline and third-party scripts. The theme bootstrap script moved to a file for
  this.

## Consequences

- A stolen account, database or backend does not reveal tokens or keys. Using them still needs this browser
  profile plus the passkey or passphrase.
- No recovery and no sync: clearing site data or switching browser means adding secrets again. For SSH, keys can
  be generated per browser and authorised on servers like any other key.
- While unlocked, script running in the page (XSS) can use the keys, though not read private keys out. The CSP
  narrows that.
- Secrets still reach the backend when used: a telemetry token is sent for the length of a live session, and SSH
  signs in the browser (ADR-0009). The guarantee is "not stored", not "never seen".

## Alternatives considered

- **Encrypted in the database with a per-user key**: still recoverable by whoever controls the backend.
- **Client TLS certificates (mTLS)**: strong, but installed and managed outside the app, and they would only gate
  access to helpdesk, not protect the downstream secrets.
