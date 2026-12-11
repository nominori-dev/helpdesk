import { z } from 'zod'

export const SEVERITIES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'] as const
export const REPORT_STATUSES = ['NEW', 'PROCESSING', 'DONE', 'FAILED', 'MANUAL'] as const
export const WORKFLOW_STATUSES = ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'] as const
export const SORTABLE = ['id', 'title', 'project', 'severity', 'status', 'workflowStatus', 'receivedAt'] as const
export type SortField = (typeof SORTABLE)[number]

/** URL state of the reports list: every filter is shareable and survives reloads. */
export const reportsSearchSchema = z.object({
  q: z.string().optional().catch(undefined),
  projectId: z.coerce.number().int().positive().optional().catch(undefined),
  status: z.enum(REPORT_STATUSES).optional().catch(undefined),
  workflowStatus: z.enum(WORKFLOW_STATUSES).optional().catch(undefined),
  severity: z.enum(SEVERITIES).optional().catch(undefined),
  page: z.coerce.number().int().min(0).optional().catch(undefined),
  sort: z.enum(SORTABLE).optional().catch(undefined),
  dir: z.enum(['asc', 'desc']).optional().catch(undefined),
})
export type ReportsSearch = z.infer<typeof reportsSearchSchema>

export const PAGE_SIZE = 25
