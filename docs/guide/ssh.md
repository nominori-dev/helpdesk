# Web SSH

Admins can open a terminal to configured servers from the **SSH** page. The private key never leaves your
browser: it lives in the browser vault and signs the login there
([ADR-0009](../adr/0009-web-ssh-browser-keys.md)).

## Set up

1. **Add a host**: name, address, port and default user.
2. **Add a key** under *Keys in this browser* (unlock the vault first):
   - **Generate key** creates an ECDSA P-256 key in the browser. This is recommended.
   - **Import** reads an unencrypted OpenSSH ECDSA P-256 key (`ssh-keygen -t ecdsa -b 256`).
3. Copy the public key and add it to `~/.ssh/authorized_keys` of the remote user on each server.

The helpdesk backend must reach the server's SSH port.

## Connect

Open the host, pick the key and the remote user, and press **Connect**.

On the first connection, helpdesk shows the server's host key fingerprint. Compare it with the server's own:

```bash
ssh-keygen -lf /etc/ssh/ssh_host_ecdsa_key.pub
```

Then trust it. From then on, a different host key stops the connection. After a planned key change, use
**Forget host key** in the host settings.

## Limits and logging

- Terminals close after 15 minutes without input or output. Each admin can have 3 open, the instance 20.
  Configure this with `helpdesk.ssh.*`.
- **Recent sessions** shows who connected where and when. What you type and see is never stored.
- Behind the bundled nginx, the terminal WebSocket is proxied at `/internal/api/ssh/terminal/`. Other reverse
  proxies in front of the admin frontend must allow WebSocket upgrades on that path.
