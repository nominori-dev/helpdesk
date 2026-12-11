import { cn } from '@/lib/utils'

/** Helpdesk mark: a triangle (Vercel-like) with a bug-dot, drawn in currentColor. */
export function Logo({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" aria-hidden className={cn('size-5', className)}>
      <path d="M12 2.5 22 20.5H2z" fill="currentColor" />
      <circle cx="12" cy="15" r="2.2" className="fill-background" />
    </svg>
  )
}
