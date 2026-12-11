import { createFileRoute } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { ComingSoon } from '@/components/coming-soon'

export const Route = createFileRoute('/_app/connections')({
  component: function Page() {
    const { t } = useTranslation()
    return <ComingSoon title={t('nav.connections')} />
  },
})
