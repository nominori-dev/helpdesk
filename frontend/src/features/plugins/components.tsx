import { Link as RouterLink } from '@tanstack/react-router'
import { AlertTriangle, CheckCircle2, ChevronRight, ExternalLink, Info, Loader2, XCircle } from 'lucide-react'
import { createContext, type ReactNode, useContext, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { FormField } from '@/components/form-field'
import { Markdown } from '@/components/markdown'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Switch } from '@/components/ui/switch'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { Textarea } from '@/components/ui/textarea'
import { cn } from '@/lib/utils'
import type { FormNode, UiNode } from './ui-nodes.gen'

/**
 * The component library of plugins (ADR-0013). A plugin sends a tree of these as data; the backend has already checked
 * it against the catalog. Every look is decided here with the app's own components and tokens: values from a plugin are
 * shown as text, compared with closed lists or used as http(s) links, never as class names, styles or markup.
 */

export interface PluginActions {
  /** Calls the plugin; [source] is the button or form that shows the progress. */
  run: (action: string, values: Record<string, string>, source: UiNode) => void
  /** What is running; everything else is disabled meanwhile. */
  pending: UiNode | null
}

const ActionsContext = createContext<PluginActions>({ run: () => {}, pending: null })

export function PluginView({ view, actions }: { view: UiNode; actions: PluginActions }) {
  return <ActionsContext value={actions}><Render node={view} /></ActionsContext>
}

type NodeOf<T extends UiNode['type']> = Extract<UiNode, { type: T }>

function Render({ node }: { node: UiNode }) {
  const Component = COMPONENTS[node.type] as ((props: { node: UiNode }) => ReactNode) | undefined
  return Component ? <Component node={node} /> : null
}

const renderAll = (nodes: UiNode[]) => nodes.map((n, i) => <Render key={i} node={n} />)

const GAP = { small: 'gap-2', medium: 'gap-4', large: 'gap-6' }
const COLUMNS = { 2: '@md:grid-cols-2', 3: '@md:grid-cols-2 @2xl:grid-cols-3', 4: 'grid-cols-2 @2xl:grid-cols-4' }
const TEXT_TONE = { default: '', muted: 'text-muted-foreground', success: 'text-status-success', warning: 'text-status-warning', danger: 'text-status-failed' }
const DOT = { default: 'bg-status-new', info: 'bg-status-processing', success: 'bg-status-success', warning: 'bg-status-warning', danger: 'bg-status-failed' }
const CALLOUT = {
  default: { icon: Info, box: 'bg-muted/30', color: 'text-muted-foreground' },
  info: { icon: Info, box: 'border-status-processing/40 bg-status-processing/10', color: 'text-status-processing' },
  success: { icon: CheckCircle2, box: 'border-status-success/40 bg-status-success/10', color: 'text-status-success' },
  warning: { icon: AlertTriangle, box: 'border-status-warning/40 bg-status-warning/10', color: 'text-status-warning' },
  danger: { icon: XCircle, box: 'border-status-failed/40 bg-status-failed/10', color: 'text-status-failed' },
}

type Target = { href?: string; reportId?: number }

/** A link to a report or, in a new tab, to a website; plain content when there is no target. */
function To({ target, className, children }: { target: Target; className?: string; children: ReactNode }) {
  if (target.reportId !== undefined) return <RouterLink to="/reports/$id" params={{ id: String(target.reportId) }} className={className}>{children}</RouterLink>
  if (target.href && /^https?:\/\//i.test(target.href)) return <a href={target.href} target="_blank" rel="noreferrer" className={className}>{children}</a>
  return <>{children}</>
}

const linkClass = 'underline underline-offset-4 decoration-foreground/30 hover:decoration-foreground'

function StatusBadge({ text, tone = 'default' }: { text: string; tone?: keyof typeof DOT }) {
  return (
    <span className="inline-flex h-5 max-w-full shrink-0 items-center gap-1.5 rounded-full border px-2 text-xs font-medium">
      <span className={cn('size-1.5 shrink-0 rounded-full', DOT[tone])} />
      <span className="truncate">{text}</span>
    </span>
  )
}

export const COMPONENTS: { [T in UiNode['type']]: (props: { node: NodeOf<T> }) => ReactNode } = {
  Stack: ({ node }) => <div className={cn('grid min-w-0 content-start', GAP[node.gap ?? 'medium'])}>{renderAll(node.children)}</div>,
  Row: ({ node }) => <div className={cn('flex min-w-0 flex-wrap items-center', GAP[node.gap ?? 'small'])}>{renderAll(node.children)}</div>,
  Grid: ({ node }) => (
    <div className="@container min-w-0"><div className={cn('grid', COLUMNS[node.columns ?? '2'], GAP[node.gap ?? 'medium'])}>{renderAll(node.children)}</div></div>
  ),
  Card: ({ node }) => (
    <section className="min-w-0 rounded-xl border bg-card">
      {node.title && <h3 className="border-b px-4 py-3 text-[13px] font-medium">{node.title}</h3>}
      <div className="grid gap-4 p-4">{renderAll(node.children)}</div>
    </section>
  ),
  Divider: () => <hr className="border-border" />,

  Heading: ({ node }) => <h3 className="font-medium break-words">{node.text}</h3>,
  Text: ({ node }) => (
    <p className={cn('min-w-0 whitespace-pre-wrap [overflow-wrap:anywhere]', node.size === 'small' ? 'text-xs' : 'text-sm', TEXT_TONE[node.tone ?? 'default'])}>{node.text}</p>
  ),
  Markdown: ({ node }) => <Markdown images={false}>{node.text}</Markdown>,
  Code: ({ node }) => <pre className="max-h-96 overflow-auto rounded-lg border bg-muted/30 p-3 font-mono text-xs leading-relaxed">{node.text}</pre>,
  Badge: ({ node }) => <StatusBadge text={node.text} tone={node.tone} />,
  Link: ({ node }) => (
    <To target={node} className={cn('inline-flex max-w-full items-center gap-1 justify-self-start text-sm', linkClass)}>
      <span className="truncate">{node.text}</span>
      {node.reportId === undefined && <ExternalLink className="size-3 shrink-0" />}
    </To>
  ),
  KeyValue: ({ node }) => (
    <dl className="grid grid-cols-[auto_minmax(0,1fr)] gap-x-4 gap-y-2.5 text-[13px]">
      {node.items.map((item, i) => (
        <div key={i} className="contents">
          <dt className="text-muted-foreground">{item.label}</dt>
          <dd className="text-right [overflow-wrap:anywhere]"><To target={item} className={linkClass}>{item.value}</To></dd>
        </div>
      ))}
    </dl>
  ),
  Stat: ({ node }) => (
    <div className="min-w-0">
      <p className="truncate text-[13px] text-muted-foreground">{node.label}</p>
      <p className={cn('mt-1 truncate text-2xl font-semibold tracking-tight tabular-nums', node.tone && node.tone !== 'default' && TEXT_TONE[node.tone === 'info' ? 'default' : node.tone])}>{node.value}</p>
      {node.hint && <p className="mt-0.5 truncate text-xs text-muted-foreground">{node.hint}</p>}
    </div>
  ),
  Table: ({ node }) => (
    <div className="min-w-0 overflow-x-auto rounded-xl border">
      <Table>
        <TableHeader>
          <TableRow>{node.columns.map((c, i) => <TableHead key={i} className={cn(c.align === 'right' && 'text-right')}>{c.label}</TableHead>)}</TableRow>
        </TableHeader>
        <TableBody>
          {node.rows.map((row, r) => (
            <TableRow key={r}>
              {row.cells.map((cell, i) => (
                <TableCell key={i} className={cn(node.columns[i]?.align === 'right' && 'text-right tabular-nums')}>
                  {i === 0 ? <To target={row} className={linkClass}>{cell}</To> : cell}
                </TableCell>
              ))}
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </div>
  ),
  List: ({ node }) => (
    <ul className="min-w-0 divide-y overflow-hidden rounded-xl border">
      {node.items.map((item, i) => {
        const linked = item.href !== undefined || item.reportId !== undefined
        const row = cn('flex items-center gap-3 px-3 py-2.5', linked && 'transition-colors hover:bg-muted/40')
        const body = (
          <>
            <div className="min-w-0 flex-1">
              <p className="truncate text-[13px] font-medium">{item.title}</p>
              {item.description && <p className="line-clamp-2 text-xs text-muted-foreground">{item.description}</p>}
            </div>
            {item.badge && <StatusBadge text={item.badge} tone={item.tone} />}
            {linked && (item.reportId === undefined ? <ExternalLink className="size-3.5 shrink-0 text-muted-foreground" /> : <ChevronRight className="size-3.5 shrink-0 text-muted-foreground" />)}
          </>
        )
        return <li key={i}>{linked ? <To target={item} className={row}>{body}</To> : <div className={row}>{body}</div>}</li>
      })}
    </ul>
  ),
  Progress: ({ node }) => (
    <div className="grid gap-1.5">
      <div className="flex justify-between gap-3 text-[13px]"><span className="truncate">{node.label}</span><span className="text-muted-foreground tabular-nums">{Math.round(node.value)}%</span></div>
      <div role="progressbar" aria-label={node.label} aria-valuenow={Math.round(node.value)} aria-valuemin={0} aria-valuemax={100} className="h-1.5 overflow-hidden rounded-full bg-muted">
        <div className="h-full rounded-full bg-foreground" style={{ width: `${node.value}%` }} />
      </div>
    </div>
  ),
  BarChart: function BarChart({ node }) {
    const { i18n } = useTranslation()
    const max = Math.max(...node.items.map((i) => i.value), 0)
    return (
      <ul className="grid grid-cols-[minmax(0,auto)_minmax(4rem,1fr)_auto] items-center gap-x-3 gap-y-2 text-[13px]">
        {node.items.map((item, i) => (
          <li key={i} className="contents">
            <span className="truncate text-muted-foreground">{item.label}</span>
            <span className="h-2 rounded-r-sm bg-foreground/80" style={{ width: `${max ? Math.max((item.value / max) * 100, item.value ? 1 : 0) : 0}%` }} />
            <span className="text-right tabular-nums">{item.value.toLocaleString(i18n.language)}</span>
          </li>
        ))}
      </ul>
    )
  },
  Callout: ({ node }) => {
    const { icon: Icon, box, color } = CALLOUT[node.tone ?? 'default']
    return (
      <div className={cn('flex gap-2.5 rounded-lg border px-3 py-2.5 text-[13px]', box)}>
        <Icon className={cn('mt-0.5 size-4 shrink-0', color)} />
        <div className="min-w-0">
          {node.title && <p className="font-medium break-words">{node.title}</p>}
          <p className="whitespace-pre-wrap [overflow-wrap:anywhere]">{node.text}</p>
        </div>
      </div>
    )
  },
  EmptyState: ({ node }) => (
    <div className="rounded-xl border border-dashed px-4 py-8 text-center text-[13px]">
      <p className="font-medium">{node.title}</p>
      {node.description && <p className="mx-auto mt-1 max-w-sm text-muted-foreground">{node.description}</p>}
    </div>
  ),

  Button: function PluginButton({ node }) {
    const { t } = useTranslation(['plugins'])
    const { run, pending } = useContext(ActionsContext)
    const [asking, setAsking] = useState(false)
    const danger = node.variant === 'danger'
    const go = () => run(node.action, node.values ?? {}, node)
    return (
      <>
        <Button
          type="button" size="sm" disabled={!!pending} className="justify-self-start"
          variant={danger ? 'destructive' : node.variant === 'primary' ? 'default' : 'outline'}
          onClick={() => (danger || node.confirm ? setAsking(true) : go())}
        >
          {pending === node && <Loader2 className="animate-spin" />}
          {node.label}
        </Button>
        <ConfirmDialog
          open={asking} onOpenChange={setAsking} title={node.label} description={node.confirm ?? t('plugins:view.confirm')}
          confirmLabel={node.label} destructive={danger} onConfirm={async () => go()}
        />
      </>
    )
  },
  Form: ({ node }) => <PluginForm node={node} />,
  TextField: function TextField({ node }) {
    const field = useField(node.name)
    const props = {
      id: field.id, value: field.value, placeholder: node.placeholder, maxLength: 5000, 'aria-invalid': !!field.error,
      onChange: (e: { target: { value: string } }) => field.set(e.target.value),
    }
    return (
      <FormField id={field.id} label={<FieldLabel node={node} />} error={field.error} hint={node.hint}>
        {node.multiline ? <Textarea {...props} className="min-h-24" /> : <Input {...props} autoComplete="off" />}
      </FormField>
    )
  },
  SelectField: function SelectField({ node }) {
    const field = useField(node.name)
    return (
      <FormField id={field.id} label={<FieldLabel node={node} />} error={field.error} hint={node.hint}>
        <Select value={field.value} onValueChange={field.set}>
          <SelectTrigger id={field.id} className="w-full" aria-invalid={!!field.error}><SelectValue /></SelectTrigger>
          {/* an empty value is reserved by the select for "nothing chosen" */}
          <SelectContent>{node.options.filter((o) => o.value).map((o) => <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>)}</SelectContent>
        </Select>
      </FormField>
    )
  },
  SwitchField: function SwitchField({ node }) {
    const field = useField(node.name)
    return (
      <div className="flex items-center justify-between gap-4">
        <div className="min-w-0">
          <Label htmlFor={field.id}>{node.label}</Label>
          {node.hint && <p className="text-xs text-muted-foreground">{node.hint}</p>}
        </div>
        <Switch id={field.id} checked={field.value === 'true'} onCheckedChange={(on) => field.set(String(on))} />
      </div>
    )
  },
}

const FieldLabel = ({ node }: { node: { label: string; required?: boolean } }) => (
  <>{node.label}{node.required && <span className="text-muted-foreground"> *</span>}</>
)

interface FormState { idPrefix: string; values: Record<string, string>; missing: string[]; set: (name: string, value: string) => void }
const FormContext = createContext<FormState | null>(null)

function useField(name: string) {
  const { t } = useTranslation()
  const form = useContext(FormContext)
  if (!form) throw new Error('Fields are only allowed in a Form')
  return {
    id: `${form.idPrefix}-${name}`,
    value: form.values[name] ?? '',
    error: form.missing.includes(name) ? t('form.required') : undefined,
    set: (value: string) => form.set(name, value),
  }
}

function PluginForm({ node }: { node: FormNode }) {
  const { t } = useTranslation()
  const { run, pending } = useContext(ActionsContext)
  const [values, setValues] = useState(() => {
    const initial: Record<string, string> = {}
    for (const child of node.children) if ('name' in child) initial[child.name] = String(child.value ?? (child.type === 'SwitchField' ? false : ''))
    return initial
  })
  const [submitted, setSubmitted] = useState(false)
  const missing = node.children.flatMap((c) => ('name' in c && 'required' in c && c.required && !values[c.name]?.trim() ? [c.name] : []))
  const form: FormState = {
    idPrefix: `plugin-${node.action}`, values, missing: submitted ? missing : [],
    set: (name, value) => setValues((old) => ({ ...old, [name]: value })),
  }
  return (
    <FormContext value={form}>
      <form noValidate className="grid gap-4" onSubmit={(e) => { e.preventDefault(); setSubmitted(true); if (!missing.length) run(node.action, values, node) }}>
        {renderAll(node.children)}
        <Button type="submit" size="sm" disabled={!!pending} className="justify-self-start">
          {pending === node && <Loader2 className="animate-spin" />}
          {node.submitLabel ?? t('actions.save')}
        </Button>
      </form>
    </FormContext>
  )
}
