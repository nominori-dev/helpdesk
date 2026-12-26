import assert from 'node:assert/strict'
import { once } from 'node:events'
import type { AddressInfo } from 'node:net'
import { test } from 'node:test'
import { createHandler, manifestOf, type PluginDefinition, serve, sign, Text, verify } from '../src/index.ts'

const secret = 'hds_test'
const plugin: PluginDefinition = {
  key: 'demo', name: 'Demo', version: '1.0', permissions: ['reports:read'],
  connections: { account: { label: 'Account', test: (v) => ({ success: v.token === 'x' }) } },
  steps: { create: { label: 'Create', connection: 'account', run: ({ report }) => ({ success: true, message: `#${report.id}` }) } },
  ui: { hello: { slot: 'page', title: 'Hello', render: ({ user }) => ({ view: Text({ text: `Hi ${user.username}` }) }) } },
  events: { 'report.created': () => { throw new Error('broken handler') } },
}
const handle = createHandler(plugin, { signingSecret: secret, basePath: '/base' })

function call(path: string, body: unknown, { key = secret, at = Date.now() } = {}) {
  const text = JSON.stringify(body)
  const timestamp = String(Math.floor(at / 1000))
  return new Request(`http://plugin/base${path}`, {
    method: 'POST', body: text, headers: { 'X-Helpdesk-Timestamp': timestamp, 'X-Helpdesk-Signature': sign(key, timestamp, path, text) },
  })
}

test('serves the manifest without functions', async () => {
  const manifest = (await (await handle(new Request('http://plugin/base/manifest'))).json()) as ReturnType<typeof manifestOf>
  assert.deepEqual(manifest.steps, [{ key: 'create', label: 'Create', connection: 'account' }] as typeof manifest.steps)
  assert.deepEqual(manifest.events, ['report.created'])
})

test('matches the signature of the backend', () => {
  // PluginClientTest.kt checks the same value
  assert.equal(sign('secret', '1700000000', '/steps/create', '{"a":1}'), 'v1=adafd36ec235c0c7348e62fdca20ddb351032f58c6757440cd3be7f7fdb68d6e')
})

test('dispatches signed calls', async () => {
  assert.deepEqual(await (await handle(call('/steps/create', { report: { id: 7 } }))).json(), { success: true, message: '#7' })
  assert.deepEqual(await (await handle(call('/connections/account/test', { values: { token: 'x' } }))).json(), { success: true })
  assert.deepEqual(await (await handle(call('/ui/hello', { user: { username: 'ada' } }))).json(), { view: { type: 'Text', text: 'Hi ada' } })
  assert.equal((await handle(call('/steps/toString', {}))).status, 404)
  assert.equal((await handle(call('/events', { type: 'report.created' }))).status, 500)
  assert.equal((await handle(call('/events', { type: 'report.status_changed' }))).status, 200)
})

test('rejects unsigned, forged and old calls', async () => {
  assert.equal((await handle(new Request('http://plugin/base/ui/hello', { method: 'POST', body: '{}' }))).status, 401)
  assert.equal((await handle(call('/ui/hello', {}, { key: 'other' }))).status, 401)
  assert.equal((await handle(call('/ui/hello', {}, { at: Date.now() - 10 * 60_000 }))).status, 401)
  assert.equal(verify(secret, 'NaN', '/x', '', 'v1='), false)
  assert.equal((await createHandler(plugin, { basePath: '/base' })(call('/ui/hello', {}))).status, 503)
})

test('runs as a server', async () => {
  const server = serve(plugin, { port: 0, signingSecret: secret, basePath: '/base' })
  await once(server, 'listening')
  const request = call('/ui/hello', { user: { username: 'bob' } })
  const response = await fetch(`http://127.0.0.1:${(server.address() as AddressInfo).port}/base/ui/hello`, { method: 'POST', headers: request.headers, body: await request.text() })
  assert.deepEqual(await response.json(), { view: { type: 'Text', text: 'Hi bob' } })
  server.close()
})
