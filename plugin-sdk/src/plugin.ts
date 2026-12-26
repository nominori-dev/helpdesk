import { createHmac, timingSafeEqual } from 'node:crypto'
import { createServer, type Server } from 'node:http'
import type { HelpdeskEvent, PluginDefinition, StepCall, Values, ViewCall } from './types.ts'

const MAX_AGE_SECONDS = 300
const MAX_BODY_BYTES = 2 * 1024 * 1024

/** The manifest Helpdesk reads when the plugin is installed. */
export function manifestOf(p: PluginDefinition) {
  return {
    apiVersion: 1,
    key: p.key,
    name: p.name,
    version: p.version,
    description: p.description,
    icon: p.icon,
    homepage: p.homepage,
    permissions: p.permissions,
    events: Object.keys(p.events ?? {}),
    connections: Object.entries(p.connections ?? {}).map(([key, { label, fields }]) => ({ key, label, fields })),
    steps: Object.entries(p.steps ?? {}).map(([key, { label, connection, fields }]) => ({ key, label, connection, fields })),
    ui: Object.entries(p.ui ?? {}).map(([key, { slot, title, adminOnly }]) => ({ key, slot, title, adminOnly })),
  }
}

/** `v1=<hex>` over `<timestamp>.<path>.<body>`; the path starts after the plugin's address. */
export function sign(secret: string, timestamp: string, path: string, body: string): string {
  return 'v1=' + createHmac('sha256', secret).update(`${timestamp}.${path}.${body}`).digest('hex')
}

export function verify(secret: string, timestamp: string | null, path: string, body: string, signature: string | null, now = Date.now()): boolean {
  if (!timestamp || !signature || !(Math.abs(now / 1000 - Number(timestamp)) <= MAX_AGE_SECONDS)) return false
  const expected = Buffer.from(sign(secret, timestamp, path, body))
  const actual = Buffer.from(signature)
  return expected.length === actual.length && timingSafeEqual(expected, actual)
}

export interface HandlerOptions {
  /** Signing secret shown when the plugin was installed. Without it only the manifest is served. */
  signingSecret?: string
  /** Path of the plugin's address, e.g. `/helpdesk` for `https://example.com/helpdesk`. */
  basePath?: string
}

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

/** Answers every call of Helpdesk. Works wherever `Request` and `Response` do. */
export function createHandler(plugin: PluginDefinition, { signingSecret, basePath = '' }: HandlerOptions = {}) {
  return async (request: Request): Promise<Response> => {
    const { pathname } = new URL(request.url)
    if (!pathname.startsWith(`${basePath}/`)) return json(404, { error: 'Not found' })
    const path = pathname.slice(basePath.length)
    if (request.method === 'GET' && path === '/manifest') return json(200, manifestOf(plugin))
    if (request.method !== 'POST') return json(404, { error: 'Not found' })
    if (!signingSecret) return json(503, { error: 'The signing secret is not configured' })

    const body = await request.text()
    if (!verify(signingSecret, request.headers.get('X-Helpdesk-Timestamp'), path, body, request.headers.get('X-Helpdesk-Signature'))) {
      return json(401, { error: 'Invalid signature' })
    }
    try {
      const answer = dispatch(plugin, path, JSON.parse(body))
      return answer ? json(200, (await answer()) ?? {}) : json(404, { error: 'Not found' })
    } catch (e) {
      console.error(`${path} failed`, e)
      return json(500, { error: 'The plugin failed' })
    }
  }
}

const own = <T>(record: Record<string, T> | undefined, key = ''): T | undefined => (record && Object.hasOwn(record, key) ? record[key] : undefined)

function dispatch(plugin: PluginDefinition, path: string, body: unknown): (() => unknown) | undefined {
  const [, area, key, rest] = path.split('/')
  if (area === 'steps' && !rest) {
    const step = own(plugin.steps, key)
    return step && (() => step.run(body as StepCall))
  }
  if (area === 'connections' && rest === 'test') {
    const connection = own(plugin.connections, key)
    return connection && (() => connection.test((body as { values: Values }).values))
  }
  if (area === 'ui' && !rest) {
    const ui = own(plugin.ui, key)
    return ui && (() => ui.render(body as ViewCall))
  }
  if (area === 'events' && !key) {
    const event = body as HelpdeskEvent
    return async () => { await plugin.events?.[event.type]?.(event) }
  }
  return undefined
}

/** Runs the plugin as a small HTTP server. Put a proxy with HTTPS in front of it when it is reached over a network. */
export function serve(plugin: PluginDefinition, { port, host = '127.0.0.1', ...options }: HandlerOptions & { port: number; host?: string }): Server {
  const handle = createHandler(plugin, options)
  return createServer(async (req, res) => {
    const chunks: Buffer[] = []
    let size = 0
    for await (const chunk of req as AsyncIterable<Buffer>) {
      size += chunk.length
      if (size > MAX_BODY_BYTES) {
        res.writeHead(413).end()
        req.destroy()
        return
      }
      chunks.push(chunk)
    }
    const headers = new Headers()
    for (const name of ['x-helpdesk-timestamp', 'x-helpdesk-signature']) {
      const value = req.headers[name]
      if (typeof value === 'string') headers.set(name, value)
    }
    const init: RequestInit = { method: req.method, headers }
    if (req.method === 'POST') init.body = Buffer.concat(chunks)
    const response = await handle(new Request(new URL(req.url ?? '/', 'http://plugin'), init))
    res.writeHead(response.status, { 'Content-Type': 'application/json' }).end(await response.text())
  }).listen(port, host)
}
