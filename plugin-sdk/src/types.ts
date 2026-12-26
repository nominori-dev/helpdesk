import type { ViewNode } from './components.gen.ts'

export type Permission = 'projects:read' | 'reports:read' | 'reports:write'
export type EventType = 'report.created' | 'report.status_changed'
export type Slot = 'report.main' | 'report.sidebar' | 'project.tab' | 'page'
export type Icon =
  | 'plug' | 'bell' | 'bug' | 'chart' | 'chat' | 'cloud' | 'code' | 'database' | 'flag' | 'mail' | 'shield' | 'ticket' | 'users' | 'wrench'
export type Severity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL'
export type WorkflowStatus = 'OPEN' | 'IN_PROGRESS' | 'RESOLVED' | 'CLOSED'

/** A setting an admin fills in. Values are always texts. */
export interface Field {
  name: string
  label: string
  /** Stored encrypted and never shown again; only for connections. */
  secret?: boolean
  /** Default: true */
  required?: boolean
  multiline?: boolean
  placeholder?: string
  default?: string
}

export type Values = Record<string, string>

/** Outcome of a pipeline action or a connection test. */
export interface Result {
  success: boolean
  message?: string
  /** What the action created; shown at the report and passed on to later steps. */
  url?: string
  /** The failure is temporary: Helpdesk tries again. */
  retryable?: boolean
}

/** A report as a pipeline sends it. Personal data in the texts is already replaced. */
export interface StepReport {
  id: number
  projectId: number
  project: string
  title: string
  description: string
  severity: Severity
  appVersion: string
  os: string
  stackTrace: string
  reproSteps: string
  receivedAt: string
}

export interface StepCall {
  /** The same for every attempt of a step for a report. Use it to never create something twice. */
  idempotencyKey: string
  /** An admin pressed "Test step"; the report is a sample with id 0. */
  test: boolean
  report: StepReport
  /** Markdown summary of the report. */
  summary: string
  /** URLs that earlier steps created, e.g. `{ github: '…' }`. */
  links: Values
  /** Values of the chosen connection, or null when the step needs none. */
  connection: Values | null
  /** The step's own settings, with `{{report.title}}` and the like filled in. */
  config: Values
}

export interface ViewCall {
  slot: Slot
  user: { id: number; username: string; role: 'ADMIN' | 'USER' }
  /** Language of the user's UI, e.g. `en`. */
  language: string
  /** Set in `report.main` and `report.sidebar`. */
  report: { id: number } | null
  /** Set in the report slots and in `project.tab`. */
  project: { id: number; name: string } | null
  /** The button or form the user used, or null when the view is opened. */
  action: { name: string; values: Values } | null
}

export interface View {
  view: ViewNode
  toast?: { message: string; tone?: 'success' | 'info' | 'danger' }
}

export interface HelpdeskEvent {
  /** The same for every attempt to deliver the event. */
  id: string
  type: EventType
  occurredAt: string
  reportId: number
  projectId: number
  from?: WorkflowStatus | null
  to?: WorkflowStatus | null
}

type Awaitable<T> = T | Promise<T>

export interface PluginDefinition {
  /** Unique name: lowercase letters, digits and `_`. It can never change. */
  key: string
  name: string
  version: string
  description?: string
  icon?: Icon
  homepage?: string
  /** What the plugin needs in the plugin API. Admins see and approve the list. */
  permissions?: Permission[]
  /** Kinds of connection, by key. */
  connections?: Record<string, { label: string; fields?: Field[]; test: (values: Values) => Awaitable<Result> }>
  /** Pipeline actions, by key. `connection` is the key of one of the plugin's connections. */
  steps?: Record<string, { label: string; connection?: string; fields?: Field[]; run: (call: StepCall) => Awaitable<Result> }>
  /** Views in the web UI, by key. */
  ui?: Record<string, { slot: Slot; title: string; adminOnly?: boolean; render: (call: ViewCall) => Awaitable<View> }>
  /** Handlers of events, by type. They need the permission `reports:read`. */
  events?: { [T in EventType]?: (event: HelpdeskEvent) => Awaitable<void> }
}
