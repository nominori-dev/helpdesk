/**
 * Fetch wrapper used by the generated client (orval mutator) and by hand-written calls.
 *
 * - Same-origin session cookie (ADR-0001); never sends credentials anywhere else.
 * - CSRF: the backend sets the XSRF-TOKEN cookie; state-changing requests echo its raw value in X-XSRF-TOKEN.
 *   If the cookie is missing (first visit, or rotated after login) it is fetched from /auth/csrf first.
 * - Errors become ApiError carrying the RFC 9457 ProblemDetail (ADR-0002).
 */

export interface FieldProblem {
  field: string
  message: string
  code?: string
}

export interface ProblemDetail {
  type?: string
  title?: string
  status: number
  detail?: string
  code?: string
  errors?: FieldProblem[]
  [key: string]: unknown
}

export class ApiError extends Error {
  readonly status: number
  readonly problem: ProblemDetail
  readonly retryAfterSeconds?: number

  constructor(problem: ProblemDetail, retryAfterSeconds?: number) {
    super(problem.detail ?? problem.title ?? `HTTP ${problem.status}`)
    this.name = 'ApiError'
    this.status = problem.status
    this.problem = problem
    this.retryAfterSeconds = retryAfterSeconds
  }
}

export const API_PREFIX = '/internal/api'
const CSRF_COOKIE = 'XSRF-TOKEN'
const CSRF_HEADER = 'X-XSRF-TOKEN'
const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS'])

type UnauthorizedListener = () => void
const unauthorizedListeners = new Set<UnauthorizedListener>()

/** Called when any request answers 401 (session expired); the app redirects to the login page. */
export function onUnauthorized(listener: UnauthorizedListener): () => void {
  unauthorizedListeners.add(listener)
  return () => unauthorizedListeners.delete(listener)
}

function readCookie(name: string): string | undefined {
  return document.cookie
    .split('; ')
    .find((c) => c.startsWith(`${name}=`))
    ?.slice(name.length + 1)
}

function dropCsrfCookie() {
  document.cookie = `${CSRF_COOKIE}=; Max-Age=0; path=/`
}

let pendingCsrf: Promise<void> | null = null

async function csrfToken(): Promise<string> {
  const existing = readCookie(CSRF_COOKIE)
  if (existing) return decodeURIComponent(existing)
  pendingCsrf ??= fetch(`${API_PREFIX}/auth/csrf`, { credentials: 'same-origin' })
    .then(() => undefined)
    .finally(() => {
      pendingCsrf = null
    })
  await pendingCsrf
  const token = readCookie(CSRF_COOKIE)
  if (!token) throw new ApiError({ status: 403, detail: 'Missing CSRF token' })
  return decodeURIComponent(token)
}

async function toApiError(res: Response): Promise<ApiError> {
  let problem: ProblemDetail = { status: res.status, title: res.statusText }
  const type = res.headers.get('content-type') ?? ''
  if (type.includes('json')) {
    try {
      problem = { ...problem, ...((await res.json()) as Partial<ProblemDetail>), status: res.status }
    } catch {
      /* keep the generic problem */
    }
  }
  const retryAfter = Number(res.headers.get('Retry-After'))
  return new ApiError(problem, Number.isFinite(retryAfter) && retryAfter > 0 ? retryAfter : undefined)
}

async function send(url: string, init: RequestInit, method: string): Promise<Response> {
  const headers = new Headers(init.headers)
  if (!headers.has('Accept')) headers.set('Accept', 'application/json')
  if (!SAFE_METHODS.has(method)) headers.set(CSRF_HEADER, await csrfToken())
  return fetch(url, { ...init, method, headers, credentials: 'same-origin' })
}

/** orval mutator: returns the parsed body (or undefined for empty responses) and throws ApiError otherwise. */
export async function apiFetch<T>(url: string, init: RequestInit = {}): Promise<T> {
  const method = (init.method ?? 'GET').toUpperCase()
  let res = await send(url, init, method)

  // A 403 on a write may be a stale CSRF token (rotated at login/logout): refresh it once and retry.
  if (res.status === 403 && !SAFE_METHODS.has(method)) {
    dropCsrfCookie()
    res = await send(url, init, method)
  }

  if (!res.ok) {
    const error = await toApiError(res)
    if (res.status === 401 && !url.endsWith('/auth/login')) unauthorizedListeners.forEach((l) => l())
    throw error
  }
  if (res.status === 204 || res.headers.get('content-length') === '0') return undefined as T
  const type = res.headers.get('content-type') ?? ''
  return (type.includes('json') ? await res.json() : await res.text()) as T
}

export default apiFetch
