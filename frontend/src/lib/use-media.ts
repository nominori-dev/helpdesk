import { useSyncExternalStore } from 'react'

/** Below Tailwind's `sm`: phones, which get one-column arrangements in every layout. */
export const PHONE = '(max-width: 639.9px)'

export function useMedia(query: string): boolean {
  return useSyncExternalStore(
    (onChange) => {
      const m = window.matchMedia(query)
      m.addEventListener('change', onChange)
      return () => m.removeEventListener('change', onChange)
    },
    () => window.matchMedia(query).matches,
  )
}
