import type { QueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { errorMessage } from '@/lib/api/errors'
import { ApiError } from '@/lib/api/http'

export const invalidatePerformance = (qc: QueryClient) =>
  qc.invalidateQueries({ predicate: (q) => typeof q.queryKey[0] === 'string' && q.queryKey[0].startsWith('/internal/api/performance') })

/** Message for a failed request; 503 means that Prometheus did not answer. */
export function usePerformanceError() {
  const { t } = useTranslation(['performance', 'common'])
  return (e: unknown) => (e instanceof ApiError && e.status === 503 ? t('performance:prometheusDown') : errorMessage(e, t('common:state.error')))
}
