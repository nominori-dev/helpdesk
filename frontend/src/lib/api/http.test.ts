import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, apiFetch, onUnauthorized } from './http'

const json = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json', ...headers } })

describe('apiFetch', () => {
  const fetchMock = vi.fn<typeof fetch>()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock)
    document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/'
  })
  afterEach(() => {
    fetchMock.mockReset()
    vi.unstubAllGlobals()
  })

  it('sends the XSRF cookie value as header on writes, not on reads', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/'
    fetchMock.mockImplementation(async () => json(200, { ok: true }))

    await apiFetch('/internal/api/me')
    await apiFetch('/internal/api/me/preferences', { method: 'PATCH', body: '{}' })

    const [, readInit] = fetchMock.mock.calls[0]!
    const [, writeInit] = fetchMock.mock.calls[1]!
    expect(new Headers(readInit!.headers).has('X-XSRF-TOKEN')).toBe(false)
    expect(new Headers(writeInit!.headers).get('X-XSRF-TOKEN')).toBe('abc123')
    expect(writeInit!.credentials).toBe('same-origin')
  })

  it('fetches a CSRF cookie first when none is set', async () => {
    fetchMock.mockImplementation(async (url) => {
      if (String(url).endsWith('/auth/csrf')) {
        document.cookie = 'XSRF-TOKEN=fresh; path=/'
        return json(200, { headerName: 'X-XSRF-TOKEN', token: 'masked' })
      }
      return new Response(null, { status: 204 })
    })

    await expect(apiFetch('/internal/api/reports/1', { method: 'DELETE' })).resolves.toBeUndefined()
    const [url, init] = fetchMock.mock.calls[1]!
    expect(url).toBe('/internal/api/reports/1')
    expect(new Headers(init!.headers).get('X-XSRF-TOKEN')).toBe('fresh')
  })

  it('turns problem details into ApiError with field errors and Retry-After', async () => {
    document.cookie = 'XSRF-TOKEN=t; path=/'
    fetchMock.mockImplementation(async () =>
      json(429, { status: 429, detail: 'Too many failed login attempts' }, { 'Retry-After': '900' }),
    )
    const error = await apiFetch('/internal/api/auth/login', { method: 'POST' }).catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(429)
    expect((error as ApiError).retryAfterSeconds).toBe(900)
    expect((error as ApiError).message).toBe('Too many failed login attempts')
  })

  it('notifies listeners on 401, except for the login call itself', async () => {
    const listener = vi.fn()
    const off = onUnauthorized(listener)
    fetchMock.mockImplementation(async () => json(401, { status: 401 }))

    await apiFetch('/internal/api/me').catch(() => undefined)
    document.cookie = 'XSRF-TOKEN=t; path=/'
    await apiFetch('/internal/api/auth/login', { method: 'POST' }).catch(() => undefined)
    off()

    expect(listener).toHaveBeenCalledTimes(1)
  })
})
