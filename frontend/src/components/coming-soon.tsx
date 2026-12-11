import { Hammer } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from './empty-state'
import { PageHeader } from './page-header'

export function ComingSoon({ title }: { title: string }) {
  const { t } = useTranslation()
  return (
    <>
      <PageHeader title={title} />
      <EmptyState icon={Hammer} title={t('state.comingSoon')} description={t('state.comingSoonDescription')} />
    </>
  )
}
