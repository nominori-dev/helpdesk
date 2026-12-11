import { Check, Copy, KeyRound } from 'lucide-react'
import { AnimatePresence, motion } from 'motion/react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import type { IssuedKeyDto } from '@/lib/api/generated/model'

/** Shows a newly issued project API key exactly once, with copy. */
export function KeyRevealDialog({ issued, onClose }: { issued: IssuedKeyDto | null; onClose: () => void }) {
  const { t } = useTranslation()
  const [copied, setCopied] = useState(false)

  const copy = async () => {
    if (!issued) return
    await navigator.clipboard.writeText(issued.apiKey)
    setCopied(true)
    window.setTimeout(() => setCopied(false), 1600)
  }

  return (
    <Dialog open={!!issued} onOpenChange={(o) => !o && onClose()}>
      <DialogContent onInteractOutside={(e) => e.preventDefault()}>
        <DialogHeader>
          <div className="mb-2 grid size-10 place-items-center rounded-full border bg-muted/50">
            <KeyRound className="size-4" />
          </div>
          <DialogTitle>{t('apiKey.title', { project: issued?.project.name ?? '' })}</DialogTitle>
          <DialogDescription>{t('apiKey.description')}</DialogDescription>
        </DialogHeader>
        <div className="flex items-center gap-2 rounded-lg border bg-muted/40 p-1 pl-3">
          <code className="min-w-0 flex-1 truncate font-mono text-[13px]" data-testid="issued-key">
            {issued?.apiKey}
          </code>
          <Button size="sm" variant="outline" onClick={() => void copy()} className="w-24">
            <AnimatePresence mode="popLayout" initial={false}>
              <motion.span key={String(copied)} initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -6 }} className="inline-flex items-center gap-1.5">
                {copied ? <Check /> : <Copy />}
                {copied ? t('apiKey.copied') : t('apiKey.copy')}
              </motion.span>
            </AnimatePresence>
          </Button>
        </div>
        <DialogFooter>
          <Button onClick={onClose}>{t('apiKey.done')}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
