import { useNavigate } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { UnderlineTabs } from '@/components/underline-tabs'
import { useMe } from '@/lib/session'

/** Sources and performance; performance is for admins only, so others see no tabs. */
export function TelemetryTabs({ value }: { value: 'sources' | 'performance' }) {
  const { t } = useTranslation(['performance'])
  const navigate = useNavigate()
  if (useMe().data?.role !== 'ADMIN') return null
  return (
    <UnderlineTabs
      value={value}
      onChange={(v) => void navigate({ to: v === 'sources' ? '/telemetry' : '/telemetry/performance' })}
      tabs={[{ value: 'sources', label: t('performance:tabs.sources') }, { value: 'performance', label: t('performance:tabs.performance') }]}
    />
  )
}
