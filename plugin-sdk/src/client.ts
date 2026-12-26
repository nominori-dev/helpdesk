import type { Permission, Severity, WorkflowStatus } from './types.ts'

export interface Project { id: number; name: string }

export interface Report {
  id: number
  projectId: number
  project: string
  title: string
  severity: Severity
  status: 'NEW' | 'PROCESSING' | 'DONE' | 'FAILED' | 'MANUAL'
  workflowStatus: WorkflowStatus
  source: 'API' | 'MANUAL' | 'AGENT' | 'PLUGIN'
  receivedAt: string
}

export interface ReportDetail extends Report {
  description: string
  appVersion?: string | null
  os: string
  stackTrace: string
  reproSteps: string
  summary: string
}

export interface NewReport {
  projectId: number
  title: string
  description?: string
  severity?: Severity
  appVersion?: string
  os?: string
  reproSteps?: string
  /** Run the project's pipeline for it. */
  runPipeline?: boolean
}

export interface ReportQuery { projectId?: number; workflowStatus?: WorkflowStatus; severity?: Severity; q?: string; page?: number; size?: number }

export class HelpdeskError extends Error {
  readonly status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

/** The plugin API: everything a plugin can do in Helpdesk, within its permissions and projects. */
export class HelpdeskClient {
  readonly #base: string
  readonly #token: string

  /** [url] is the public address of the report API; [token] was shown when the plugin was installed. */
  constructor({ url, token }: { url: string; token: string }) {
    this.#base = `${url.replace(/\/+$/, '')}/api/plugin/v1`
    this.#token = token
  }

  me = () => this.#call<{ key: string; name: string; permissions: Permission[]; projectIds: number[] | null }>('GET', '/me')
  projects = () => this.#call<Project[]>('GET', '/projects')
  report = (id: number) => this.#call<ReportDetail>('GET', `/reports/${id}`)
  createReport = (report: NewReport) => this.#call<{ id: number }>('POST', '/reports', report)
  setStatus = (id: number, status: WorkflowStatus) => this.#call<void>('PATCH', `/reports/${id}/workflow`, { status })

  reports(query: ReportQuery = {}) {
    const params = new URLSearchParams(Object.entries(query).flatMap(([k, v]) => (v === undefined ? [] : [[k, String(v)]])))
    return this.#call<{ items: Report[]; page: number; size: number; total: number }>('GET', `/reports?${params}`)
  }

  async #call<T>(method: string, path: string, body?: unknown): Promise<T> {
    const response = await fetch(this.#base + path, {
      method,
      headers: { Authorization: `Bearer ${this.#token}`, Accept: 'application/json', ...(body ? { 'Content-Type': 'application/json' } : {}) },
      body: body ? JSON.stringify(body) : null,
      signal: AbortSignal.timeout(10_000),
    })
    const text = await response.text()
    if (!response.ok) {
      let detail: string | undefined
      try { detail = (JSON.parse(text) as { detail?: string }).detail } catch { /* not JSON */ }
      throw new HelpdeskError(response.status, detail ?? `Helpdesk answered HTTP ${response.status}`)
    }
    return (text ? JSON.parse(text) : undefined) as T
  }
}
