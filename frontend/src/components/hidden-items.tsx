import { Eye, EyeOff } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'

/** The way back to blocks a layout hides: shows them for now, without changing the layout. */
export function HiddenItems({ labels, revealed, onToggle }: { labels: string[]; revealed: boolean; onToggle: () => void }) {
  const { t } = useTranslation('layout')
  if (!labels.length) return null
  return (
    <Button variant="ghost" size="sm" aria-expanded={revealed} onClick={onToggle} className="h-auto min-h-8 max-w-full justify-start justify-self-start py-1.5 text-left text-[13px] whitespace-normal text-muted-foreground">
      {revealed ? <EyeOff /> : <Eye />}
      {revealed ? t('hidden.hide') : t('hidden.show', { items: labels.join(', ') })}
    </Button>
  )
}
