import type { FieldValues, Path, UseFormSetError } from 'react-hook-form'
import { ApiError } from './http'

/** Message to show for a failed request: the backend's ProblemDetail text, or the given fallback. */
export function errorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError && error.status < 500) return error.problem.detail || error.problem.title || fallback
  return fallback
}

/** Puts validation field errors from the backend onto the form; returns true when any were applied. */
export function applyFieldErrors<T extends FieldValues>(error: unknown, setError: UseFormSetError<T>, fields: readonly string[]): boolean {
  if (!(error instanceof ApiError) || !error.problem.errors?.length) return false
  let applied = false
  for (const e of error.problem.errors) {
    if (fields.includes(e.field)) {
      setError(e.field as Path<T>, { type: 'server', message: e.message })
      applied = true
    }
  }
  return applied
}
