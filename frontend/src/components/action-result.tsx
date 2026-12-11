import { CheckCircle2, ExternalLink, XCircle } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import type { ActionResult } from '@/lib/api/generated/model'
import { spring } from '@/lib/motion'
import { cn } from '@/lib/utils'

/** Inline outcome of "Test connection" / "Test step". */
export function ActionResultBanner({ result }: { result: ActionResult | null }) {
  return (
    <AnimatePresence initial={false} mode="popLayout">
      {result && (
        <motion.div
          key={`${result.success}-${result.message}`}
          initial={{ opacity: 0, y: 6, scale: 0.98 }}
          animate={{ opacity: 1, y: 0, scale: 1 }}
          exit={{ opacity: 0, y: -4 }}
          transition={spring.ui}
          role="status"
          className={cn(
            'flex items-start gap-2 rounded-lg border px-3 py-2.5 text-[13px]',
            result.success ? 'border-status-success/40 bg-status-success/10' : 'border-status-failed/40 bg-status-failed/10',
          )}
        >
          {result.success ? (
            <CheckCircle2 className="mt-0.5 size-4 shrink-0 text-status-success" />
          ) : (
            <XCircle className="mt-0.5 size-4 shrink-0 text-status-failed" />
          )}
          <div className="min-w-0 flex-1">
            <p className="break-words">{result.message}</p>
            {result.url && (
              <a href={result.url} target="_blank" rel="noreferrer" className="mt-1 inline-flex items-center gap-1 text-muted-foreground underline-offset-4 hover:underline">
                {result.url}
                <ExternalLink className="size-3" />
              </a>
            )}
          </div>
        </motion.div>
      )}
    </AnimatePresence>
  )
}
