import type { QueryClient } from '@tanstack/react-query'

const startsWith = (prefix: string) => (q: { queryKey: readonly unknown[] }) =>
  typeof q.queryKey[0] === 'string' && q.queryKey[0].startsWith(prefix)

/** Refetches every report query: list pages, board, details. Query keys start with the request URL. */
export const invalidateReports = (qc: QueryClient) => qc.invalidateQueries({ predicate: startsWith('/internal/api/reports') })
export const invalidateProjects = (qc: QueryClient) => qc.invalidateQueries({ predicate: startsWith('/internal/api/projects') })
export const invalidateConnections = (qc: QueryClient) => qc.invalidateQueries({ predicate: startsWith('/internal/api/connections') })
export const invalidateUsers = (qc: QueryClient) => qc.invalidateQueries({ predicate: startsWith('/internal/api/users') })
