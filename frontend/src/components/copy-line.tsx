import { Check, Copy } from 'lucide-react'
import { useState } from 'react'
import { Button } from '@/components/ui/button'

/** One line of monospace text with a copy button. */
export function CopyLine({ value, label }: { value: string; label: string }) {
  const [copied, setCopied] = useState(false)
  return (
    <div className="flex w-full min-w-0 items-center gap-2 rounded-md border bg-background p-1 pl-3">
      <code className="min-w-0 flex-1 overflow-x-auto font-mono text-xs whitespace-nowrap">{value}</code>
      <Button
        size="icon" variant="ghost" className="size-7 shrink-0" aria-label={label}
        onClick={async () => { await navigator.clipboard.writeText(value); setCopied(true); window.setTimeout(() => setCopied(false), 1600) }}
      >
        {copied ? <Check /> : <Copy />}
      </Button>
    </div>
  )
}
