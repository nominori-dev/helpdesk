// Every component of the library once.
import {
  Badge, BarChart, Button, Callout, Card, Code, Divider, EmptyState, Form, Grid, Heading, KeyValue, Link, List, Markdown, Progress, Row, SelectField,
  Stack, Stat, SwitchField, Table, Text, TextField, type View, type ViewCall,
} from '../../plugin-sdk/src/index.ts'

export function gallery({ action }: ViewCall): View {
  return {
    ...(action && { toast: { message: `"${action.name}" with ${JSON.stringify(action.values)}`.slice(0, 200), tone: 'info' } }),
    view: Stack({
      gap: 'large',
      children: [
        Heading({ text: 'Text' }),
        Stack({
          gap: 'small',
          children: [
            Text({ text: 'Default text.' }), Text({ text: 'Muted small text.', tone: 'muted', size: 'small' }), Text({ text: 'Dangerous text.', tone: 'danger' }),
            Markdown({ text: '**Markdown** with `code`, [links](https://example.com) and\n\n- lists' }), Code({ text: 'Error: boom\n    at main.ts:1' }),
            Row({ children: [Badge({ text: 'Default' }), Badge({ text: 'Info', tone: 'info' }), Badge({ text: 'Success', tone: 'success' }), Badge({ text: 'Warning', tone: 'warning' }), Badge({ text: 'Danger', tone: 'danger' })] }),
            Link({ text: 'example.com', href: 'https://example.com' }),
          ],
        }),
        Divider(),
        Heading({ text: 'Data' }),
        Grid({
          columns: '4',
          children: [
            Card({ children: [Stat({ label: 'Open', value: '12', hint: '3 more than last week' })] }), Card({ children: [Stat({ label: 'Failed', value: '2', tone: 'danger' })] }),
            Card({ children: [Stat({ label: 'Resolved', value: '118', tone: 'success' })] }), Card({ children: [Stat({ label: 'Median age', value: '4 h' })] }),
          ],
        }),
        Grid({
          children: [
            Card({ title: 'Details', children: [KeyValue({ items: [{ label: 'Service', value: 'checkout' }, { label: 'Runbook', value: 'Open', href: 'https://example.com/runbook' }] }), Progress({ value: 64, label: 'Migration' })] }),
            Card({ title: 'By version', children: [BarChart({ items: [{ label: '2.4.0', value: 42 }, { label: '2.3.1', value: 17 }, { label: '2.3.0', value: 3 }] })] }),
          ],
        }),
        Table({ columns: [{ label: 'Ticket' }, { label: 'Queue' }, { label: 'Votes', align: 'right' }], rows: [{ cells: ['DEMO-1', 'Support', '12'], href: 'https://example.com/1' }, { cells: ['DEMO-2', 'Platform team', '3'] }] }),
        List({ items: [{ title: 'With a link', description: 'Second line', badge: 'Open', tone: 'warning', href: 'https://example.com' }, { title: 'Without one' }] }),
        Divider(),
        Heading({ text: 'Messages' }),
        Callout({ text: 'Neutral.' }), Callout({ title: 'Good news', text: 'It worked.', tone: 'success' }), Callout({ title: 'Careful', text: 'Something needs attention.', tone: 'warning' }),
        EmptyState({ title: 'Nothing here', description: 'Explain what to do next.' }),
        Divider(),
        Heading({ text: 'Actions' }),
        Row({ children: [Button({ label: 'Primary', action: 'primary', variant: 'primary' }), Button({ label: 'Secondary', action: 'secondary', values: { id: '7' } }), Button({ label: 'Delete', action: 'delete', variant: 'danger', confirm: 'This is only a demo.' })] }),
        Card({
          title: 'Form',
          children: [Form({
            action: 'save',
            children: [
              TextField({ name: 'name', label: 'Name', required: true, placeholder: 'Ada' }), TextField({ name: 'note', label: 'Note', multiline: true, hint: 'Optional' }),
              SelectField({ name: 'team', label: 'Team', value: 'a', options: [{ value: 'a', label: 'Team A' }, { value: 'b', label: 'Team B' }] }), SwitchField({ name: 'notify', label: 'Notify the team', value: true }),
            ],
          })],
        }),
      ],
    }),
  }
}
