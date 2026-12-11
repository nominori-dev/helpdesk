import { createFileRoute } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { ComingSoon } from '@/components/coming-soon'

export const Route = createFileRoute('/_app/projects/')({
  component: function Projects() {
    const { t } = useTranslation()
    return <ComingSoon title={t('nav.projects')} />
  },
})
