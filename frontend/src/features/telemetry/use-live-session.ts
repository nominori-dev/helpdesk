import { useCallback, useEffect, useRef, useState } from 'react'
import { telemetryOpen } from '@/lib/api/generated/telemetry/telemetry'
import { API_PREFIX } from '@/lib/api/http'
import type { Scrape } from './metrics'

export interface LogEntry {
  /** Local sequence number, stable React key. */
  seq: number
  at: number | null
  level: string | null
  text: string
  service?: string | null
  attributes?: Record<string, string> | null
}

export type LiveStatus = 'idle' | 'connecting' | 'live' | 'ended'

/** Scrapes kept for charts (≈15 min at 5 s). */
const MAX_SCRAPES = 180
const MAX_LOGS = 5000

/**
 * One live telemetry session (ADR-0008): opens it with the source's token, follows its event stream, and keeps a
 * short rolling window in memory. Stopping closes the stream, which ends the session (and drops the token) on the
 * server. A dropped stream is not resumed: the session is gone, so the caller starts a new one.
 */
export function useLiveSession(sourceId: number) {
  const [status, setStatus] = useState<LiveStatus>('idle')
  const [scrapes, setScrapes] = useState<Scrape[]>([])
  const [logs, setLogs] = useState<LogEntry[]>([])
  const [health, setHealth] = useState<string | null>(null)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const source = useRef<EventSource | null>(null)
  const seq = useRef(0)

  const stop = useCallback(() => {
    source.current?.close()
    source.current = null
    setStatus((s) => (s === 'idle' ? s : 'ended'))
  }, [])

  const start = useCallback(async (token: string | null) => {
    source.current?.close()
    setStatus('connecting')
    setErrors({})
    let id: string
    try {
      id = (await telemetryOpen({ sourceId, token })).id
    } catch (e) {
      setStatus('idle')
      throw e
    }
    const es = new EventSource(`${API_PREFIX}/telemetry/sessions/${encodeURIComponent(id)}/events`, { withCredentials: true })
    source.current = es
    const on = <T,>(name: string, handle: (data: T) => void) =>
      es.addEventListener(name, (e) => {
        try {
          handle(JSON.parse((e as MessageEvent<string>).data) as T)
        } catch {
          // ignore malformed frames
        }
      })
    es.onopen = () => setStatus('live')
    // The server never resumes a session: any error ends it for good.
    es.onerror = () => { es.close(); if (source.current === es) { source.current = null; setStatus('ended') } }
    on<Scrape>('metrics', (s) => setScrapes((prev) => [...prev.slice(-(MAX_SCRAPES - 1)), s]))
    on<{ lines: Omit<LogEntry, 'seq'>[] }>('logs', ({ lines }) =>
      setLogs((prev) => [...prev, ...lines.map((l) => ({ ...l, seq: seq.current++ }))].slice(-MAX_LOGS)))
    on<{ status: string }>('health', ({ status: s }) => setHealth(s))
    on<{ part: string; message: string }>('scrape-error', ({ part, message }) => setErrors((prev) => ({ ...prev, [part]: message })))
    on<{ part: string }>('recovered', ({ part }) => setErrors(({ [part]: _gone, ...rest }) => rest))
  }, [sourceId])

  const clearLogs = useCallback(() => setLogs([]), [])

  useEffect(() => () => source.current?.close(), [])

  return { status, scrapes, logs, health, errors, start, stop, clearLogs }
}
