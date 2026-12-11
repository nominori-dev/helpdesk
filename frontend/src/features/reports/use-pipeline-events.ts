import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { API_PREFIX } from '@/lib/api/http'
import { invalidateReports } from '@/lib/api/invalidate'

export interface PipelineProgress {
  kind: 'RUN_STARTED' | 'STEP' | 'RUN_FINISHED'
  reportId: number
  reportStatus: string
  stepId?: number | null
  step?: string | null
  stepStatus?: 'SUCCESS' | 'FAILED' | 'SKIPPED' | null
  url?: string | null
}

/**
 * Live pipeline progress for one report over SSE (GET /pipeline/events?reportId=). Every event refetches the report
 * queries; the hook also exposes the latest event so the timeline can show the running step before the refetch lands.
 * EventSource reconnects on its own after the server's stream timeout.
 */
export function usePipelineEvents(reportId: number) {
  const queryClient = useQueryClient()
  const [last, setLast] = useState<PipelineProgress | null>(null)

  useEffect(() => {
    if (typeof EventSource === 'undefined') return
    const source = new EventSource(`${API_PREFIX}/pipeline/events?reportId=${reportId}`, { withCredentials: true })
    const onEvent = (e: MessageEvent<string>) => {
      try {
        const event = JSON.parse(e.data) as PipelineProgress
        setLast(event)
        void invalidateReports(queryClient)
      } catch {
        // ignore malformed frames
      }
    }
    source.addEventListener('pipeline', onEvent)
    return () => {
      source.removeEventListener('pipeline', onEvent)
      source.close()
    }
  }, [reportId, queryClient])

  return last
}
