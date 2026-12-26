// A plugin that uses every extension point. Tickets are kept in memory; nothing is sent anywhere.
// Run: node plugin.ts (see README.md)
import {
  BarChart, Button, Callout, Card, EmptyState, Form, Grid, HelpdeskClient, KeyValue, List, type PluginDefinition, Row, SelectField, serve, Stack, Stat,
  Text, TextField, Badge,
} from '../../plugin-sdk/src/index.ts'
import { gallery } from './gallery.ts'

const { PORT = '8099', HELPDESK_URL = 'http://localhost:8080', HELPDESK_PLUGIN_TOKEN, HELPDESK_SIGNING_SECRET } = process.env
const helpdesk = new HelpdeskClient({ url: HELPDESK_URL, token: HELPDESK_PLUGIN_TOKEN ?? '' })

interface Ticket { key: string; title: string; queue: string; reportId: number }
const tickets = new Map<string, Ticket>()
const QUEUES = [{ value: 'support', label: 'Support' }, { value: 'platform', label: 'Platform team' }]

/** [id] makes a repeated call find the first ticket instead of creating a second one. */
function createTicket(id: string, ticket: Omit<Ticket, 'key'>): Ticket {
  const existing = tickets.get(id)
  if (existing) return existing
  const created = { ...ticket, key: `DEMO-${tickets.size + 1}` }
  tickets.set(id, created)
  return created
}
const urlOf = (t: Ticket) => `https://tickets.example.com/${t.key}`

const plugin: PluginDefinition = {
  key: 'demo_tickets',
  name: 'Demo tickets',
  version: '1.0.0',
  description: 'Example plugin: creates pretend tickets for reports.',
  icon: 'ticket',
  permissions: ['projects:read', 'reports:read', 'reports:write'],

  connections: {
    account: {
      label: 'Demo ticket account',
      fields: [
        { name: 'workspace', label: 'Workspace', placeholder: 'acme' },
        { name: 'token', label: 'Token', secret: true, placeholder: 'any text' },
      ],
      test: ({ workspace, token }) => (token ? { success: true, message: `Signed in to ${workspace}` } : { success: false, message: 'The token is missing' }),
    },
  },

  steps: {
    create_ticket: {
      label: 'Create demo ticket',
      connection: 'account',
      fields: [
        { name: 'title', label: 'Title', default: '[{{report.severity}}] {{report.title}}' },
        { name: 'queue', label: 'Queue', default: 'support' },
      ],
      run: ({ idempotencyKey, test, report, config }) => {
        if (test) return { success: true, message: `Would create "${config.title}"` }
        const ticket = createTicket(idempotencyKey, { title: config.title ?? report.title, queue: config.queue ?? 'support', reportId: report.id })
        return { success: true, message: `Created ${ticket.key}`, url: urlOf(ticket) }
      },
    },
  },

  ui: {
    tickets: {
      slot: 'report.sidebar',
      title: 'Demo tickets',
      render: ({ report, user, action }) => {
        const reportId = report!.id
        let created: Ticket | undefined
        if (action?.name === 'create') {
          created = createTicket(`report-${reportId}-${tickets.size}`, { title: action.values.title ?? '', queue: action.values.queue ?? 'support', reportId })
        }
        const mine = [...tickets.values()].filter((t) => t.reportId === reportId)
        return {
          view: Stack({
            children: [
              mine.length
                ? List({ items: mine.map((t) => ({ title: t.key, description: t.title, badge: t.queue, tone: 'info', href: urlOf(t) })) })
                : Text({ text: `No tickets yet, ${user.username}.`, tone: 'muted', size: 'small' }),
              Form({
                action: 'create',
                submitLabel: 'Create ticket',
                children: [
                  TextField({ name: 'title', label: 'Title', required: true }),
                  SelectField({ name: 'queue', label: 'Queue', value: 'support', options: QUEUES }),
                ],
              }),
            ],
          }),
          ...(created && { toast: { message: `Created ${created.key}` } }),
        }
      },
    },
    triage: {
      slot: 'report.main',
      title: 'Triage',
      render: async ({ report, project, action }) => {
        if (action?.name === 'start') await helpdesk.setStatus(report!.id, 'IN_PROGRESS')
        const current = await helpdesk.report(report!.id)
        const others = await helpdesk.reports({ projectId: project!.id, severity: current.severity, size: 6 })
        const similar = others.items.filter((r) => r.id !== current.id).slice(0, 5)
        return {
          view: Stack({
            children: [
              Row({
                children: [
                  Badge({ text: current.workflowStatus, tone: current.workflowStatus === 'OPEN' ? 'warning' : 'success' }),
                  ...(current.workflowStatus === 'OPEN' ? [Button({ label: 'Start work', action: 'start', variant: 'primary', confirm: 'Move this report to "In progress"?' })] : []),
                ],
              }),
              similar.length
                ? List({ items: similar.map((r) => ({ title: r.title, description: `#${r.id}`, badge: r.severity, reportId: r.id })) })
                : EmptyState({ title: `No other ${current.severity} reports in ${project!.name}` }),
            ],
          }),
        }
      },
    },
    statistics: {
      slot: 'project.tab',
      title: 'Statistics',
      render: async ({ project }) => {
        const { items, total } = await helpdesk.reports({ projectId: project!.id, size: 100 })
        const count = (severity: string) => items.filter((r) => r.severity === severity).length
        return {
          view: Stack({
            children: [
              Grid({
                columns: '3',
                children: [
                  Card({ children: [Stat({ label: 'Reports', value: String(total) })] }),
                  Card({ children: [Stat({ label: 'Critical', value: String(count('CRITICAL')), tone: count('CRITICAL') ? 'danger' : 'default' })] }),
                  Card({ children: [Stat({ label: 'Tickets', value: String([...tickets.values()].filter((t) => items.some((r) => r.id === t.reportId)).length), hint: 'made by this plugin' })] }),
                ],
              }),
              Card({ title: 'Latest reports by severity', children: [BarChart({ items: ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'].map((s) => ({ label: s, value: count(s) })) })] }),
            ],
          }),
        }
      },
    },
    gallery: { slot: 'page', title: 'Component gallery', render: gallery },
    about: {
      slot: 'page',
      title: 'Demo plugin status',
      adminOnly: true,
      render: async () => {
        const me = await helpdesk.me()
        return {
          view: Stack({
            children: [
              Callout({ text: 'The plugin API works.', tone: 'success' }),
              KeyValue({ items: [{ label: 'Permissions', value: me.permissions.join(', ') }, { label: 'Projects', value: me.projectIds?.join(', ') ?? 'all' }, { label: 'Tickets', value: String(tickets.size) }] }),
            ],
          }),
        }
      },
    },
  },

  events: {
    'report.created': (e) => console.log(`report ${e.reportId} created in project ${e.projectId}`),
    'report.status_changed': (e) => console.log(`report ${e.reportId}: ${e.from} -> ${e.to}`),
  },
}

serve(plugin, { port: Number(PORT), signingSecret: HELPDESK_SIGNING_SECRET })
console.log(`Demo plugin on http://localhost:${PORT}${HELPDESK_SIGNING_SECRET ? '' : ' (no signing secret yet: only the manifest is served)'}`)
