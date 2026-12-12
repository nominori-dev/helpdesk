import { base64, isUserAuthRequest, sign } from './keys'

export type TerminalState = 'connecting' | 'authenticating' | 'open' | 'closed'

export interface TerminalCallbacks {
  onState: (state: TerminalState, reason?: string) => void
  onOutput: (bytes: Uint8Array) => void
  /** Untrusted host key: resolve true to trust it from now on. */
  onHostKey: (fingerprint: string, keyType: string) => Promise<boolean>
}

/**
 * Browser side of the terminal WebSocket (ADR-0009). Binary frames carry terminal bytes. On `sign`, the browser
 * signs with the vault key after checking the data is an SSH authentication request for this key and user.
 */
export class TerminalConnection {
  private ws?: WebSocket
  private ended = false

  constructor(
    private readonly key: CryptoKey,
    private readonly publicKey: string,
    private readonly remoteUser: string,
    private readonly cb: TerminalCallbacks,
  ) {}

  open(ticket: string) {
    const scheme = location.protocol === 'https:' ? 'wss' : 'ws'
    const ws = new WebSocket(`${scheme}://${location.host}/internal/api/ssh/terminal/${encodeURIComponent(ticket)}`)
    ws.binaryType = 'arraybuffer'
    ws.onmessage = (e) => {
      if (typeof e.data === 'string') void this.control(JSON.parse(e.data) as Record<string, unknown>)
      else this.cb.onOutput(new Uint8Array(e.data as ArrayBuffer))
    }
    ws.onclose = () => this.end()
    this.ws = ws
    this.cb.onState('connecting')
  }

  write(data: string) {
    if (this.ws?.readyState === WebSocket.OPEN) this.ws.send(new TextEncoder().encode(data))
  }

  resize(cols: number, rows: number) {
    this.send({ type: 'resize', cols, rows })
  }

  close() {
    this.ws?.close()
    this.end()
  }

  private end(reason?: string) {
    if (this.ended) return
    this.ended = true
    this.cb.onState('closed', reason)
  }

  private send(msg: object) {
    if (this.ws?.readyState === WebSocket.OPEN) this.ws.send(JSON.stringify(msg))
  }

  private async control(msg: Record<string, unknown>) {
    switch (msg.type) {
      case 'status':
        this.cb.onState(msg.state as TerminalState)
        break
      case 'hostkey':
        this.send({ type: 'hostkey', accept: await this.cb.onHostKey(String(msg.fingerprint), String(msg.keyType)) })
        break
      case 'sign': {
        const data = base64.decode(String(msg.data))
        if (!isUserAuthRequest(data, this.publicKey, this.remoteUser)) {
          this.send({ type: 'sign-error', id: msg.id })
          break
        }
        const signature = await sign(this.key, data)
        this.send({ type: 'sign-result', id: msg.id, signature: base64.encode(signature) })
        break
      }
      case 'closed':
        this.end(String(msg.reason ?? ''))
        break
    }
  }
}
