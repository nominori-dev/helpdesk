# 0009. Web SSH with browser-held keys

- Status: Deprecated (2026-12-13): disabled by default, pending an in-depth security review. See [Deprecation](#deprecation).
- Date: 2026-12-12

## Context

Admins want to open a terminal to their servers from helpdesk. A terminal is full server access. If helpdesk
stored SSH keys, a stolen Helpdesk account, a database dump or a compromised backend would hand over every
server. The browser cannot speak SSH (raw TCP) itself, so the SSH protocol has to run somewhere else.

## Decision

The backend runs the SSH client (**Apache MINA SSHD**); the **private key stays in the browser vault**
(ADR-0007) and signs the login there.

- **Hosts** (`ssh_host`) are configured by admins. Terminals reach configured hosts only, so helpdesk cannot be
  used to reach arbitrary addresses.
- **Host keys** are trusted on first use: the first connection shows the server's fingerprint, and an admin
  accepts it. After that, any other key ends the connection. "Forget host key" resets the trust after a planned
  key change, and so does changing the host's address.
- **Keys**: ECDSA P-256 (`ecdsa-sha2-nistp256`), generated in the browser or imported from an unencrypted
  OpenSSH file. The vault stores the key wrapped, and only a non-extractable copy is used to sign.
- **Login**: MINA's public-key authentication uses a custom `SshAgent` whose only identity is the browser's
  public key. Every sign request goes over the terminal WebSocket to the browser. The browser signs only an SSH
  user-auth request (RFC 4252 §7) for its own key and the chosen remote user. At most 4 signatures are allowed
  per session.
- **Opening a terminal**:
  1. An admin asks for a one-time ticket with `POST /internal/api/ssh/sessions` (session plus CSRF). The ticket
     is valid for 30 seconds.
  2. The browser opens the WebSocket `/internal/api/ssh/terminal/{ticket}`. The handshake must be same-origin
     and come from the same user, and the ticket can be used once.
- **Hardening**:
  - No agent, port or X11 forwarding.
  - No keys, `~/.ssh/config` or passwords of the server process are used.
  - Terminals close after 15 minutes idle. Each admin may have 3 and the instance 20.
- **Session log**: who, from which address, to which host and user, when, and how it ended. Never keystrokes or
  output.

## Consequences

- A stolen account, database or backend has no key to steal. Logging in to a server still needs this browser
  profile plus the vault's passkey or passphrase.
- The backend still relays the terminal session, so a compromised backend can see and inject keystrokes while a
  terminal is open. It can also ask the open browser to sign another login for the same user. The guarantee is
  "no standing access", not end-to-end secrecy.
- Ed25519, RSA and encrypted key files are not supported yet. Ed25519 needs an extra crypto provider in MINA, and
  encrypted files need `bcrypt_pbkdf` in the browser.
- A sign request blocks a MINA I/O thread until the browser answers (60 s at most). This is fine within the
  session limits.

## Alternatives considered

- **Keys stored encrypted on the server**: exactly the standing access this decision avoids.
- **Apache Guacamole**: a separate `guacd` daemon and its own user and credential store.
- **SSH certificates from a helpdesk CA**: short-lived certificates are attractive, but the CA key on the server
  would again be standing access to every server.

## Deprecation

On 2026-12-13 the feature was deprecated before its first release. The code stays in the repository, but it is
switched off until an in-depth security review is done:

- Backend: no SSH controller, WebSocket endpoint, ticket store or MINA client exists unless
  `helpdesk.ssh.enabled=true` (`@WhenSshEnabled`). The client logs a deprecation warning when it starts.
- Frontend: the **SSH** page and its routes exist only in a build with `VITE_SSH_ENABLED=true`
  (`--build-arg VITE_SSH_ENABLED=true` for the image). The API document marks the operations deprecated.
- The `ssh_host` and `ssh_session_log` tables stay; nothing writes to them while the feature is off.

Questions the review must answer before the feature is switched on again:

1. **The gateway sees everything.** The SSH session ends in the backend, so a compromised backend reads and
   injects terminal I/O while a session is open. Keeping the key in the browser prevents *lasting* access only.
2. **Unverifiable signing.** The browser checks that it signs an SSH user-auth request for its key and user, but
   it cannot check the session identifier. While a session is open, a compromised backend could get a signature
   for a login to a different host that trusts the same key (capped at 4 signatures a session).
3. **Post-quantum readiness.** Key exchange to the target is classical: MINA's `mlkem768x25519-sha256` and
   `sntrup761x25519-sha512` need BouncyCastle, which is not a dependency. Recorded sessions are exposed to
   "harvest now, decrypt later". Post-quantum user-auth keys (ML-DSA) need both an OpenSSH key type and WebCrypto
   support; a JavaScript implementation would make the private key extractable.
4. **Key types.** Only ECDSA P-256 is supported. Ed25519 and RSA (`rsa-sha2-256/512`) need review of their
   import path and server-side verification.
5. **Network pivot and abuse.** Admin-configured hosts limit targets, but helpdesk still becomes a jump host;
   review session limits, idle timeouts, audit content and whether a separate permission than ADMIN is needed.
