import { CircleCheck, CircleDot, CircleHelp, ExternalLink } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useIssueSyncLinks } from '@/lib/api/generated/issue-sync/issue-sync'
import type { IssueLinkDto } from '@/lib/api/generated/model'

const STATE_ICON = {
  OPEN: <CircleDot className="size-4 text-status-success" />,
  CLOSED: <CircleCheck className="size-4 text-muted-foreground" />,
} as const

/** External issues created for a report, with the state the status sync last saw (ADR-0006). */
export function LinkedIssues({ reportId }: { reportId: number }) {
  const { t } = useTranslation(['reports'])
  const { data } = useIssueSyncLinks(reportId)
  if (!data || data.length === 0) return null
  return (
    <section className="min-w-0 rounded-xl border bg-card">
      <h2 className="border-b px-4 py-2.5 text-sm font-medium">{t('reports:detail.linkedIssues')}</h2>
      <ul className="divide-y">
        {data.map((link) => <Row key={link.id} link={link} />)}
      </ul>
    </section>
  )
}

function Row({ link }: { link: IssueLinkDto }) {
  const { t } = useTranslation(['reports', 'common'])
  const label = `${link.project}#${link.number}`
  const state = link.state ? t(`reports:detail.issueState.${link.state}`) : t('reports:detail.issueState.UNKNOWN')
  return (
    <li className="flex items-center gap-2 px-4 py-2.5 text-[13px]">
      <span title={state} aria-label={state}>{link.state ? STATE_ICON[link.state] : <CircleHelp className="size-4 text-muted-foreground" />}</span>
      <span className="text-muted-foreground">{t(`common:connectionType.${link.provider}`)}</span>
      {link.url ? (
        <a href={link.url} target="_blank" rel="noreferrer" className="flex min-w-0 items-center gap-1 truncate hover:underline">
          {label}
          <ExternalLink className="size-3 shrink-0" />
        </a>
      ) : (
        <span className="truncate">{label}</span>
      )}
      <span className="ml-auto text-muted-foreground">{state}</span>
    </li>
  )
}
