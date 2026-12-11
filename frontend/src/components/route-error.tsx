import { type ErrorComponentProps, useRouter } from '@tanstack/react-router'
import { useQueryErrorResetBoundary } from '@tanstack/react-query'
import { CloudOff } from 'lucide-react'
import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/empty-state'
import { Button } from '@/components/ui/button'

/** Default route error screen, e.g. when the backend is unreachable while loading the session. */
export function RouteError({ reset }: ErrorComponentProps) {
  const { t } = useTranslation()
  const router = useRouter()
  const queryReset = useQueryErrorResetBoundary()
  useEffect(() => queryReset.reset(), [queryReset])
  return (
    <div className="grid min-h-svh place-items-center p-6">
      <EmptyState
        icon={CloudOff}
        title={t('state.error')}
        description={t('state.errorDescription')}
        action={
          <Button
            size="sm"
            variant="outline"
            onClick={() => {
              reset()
              void router.invalidate()
            }}
          >
            {t('actions.retry')}
          </Button>
        }
      />
    </div>
  )
}
