import { Languages } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { LANGUAGE_NAMES, LANGUAGES, type Language } from '@/i18n'
import { cn } from '@/lib/utils'

export function LanguageSelect({ onChange, className }: { onChange: (l: Language) => void; className?: string }) {
  const { i18n, t } = useTranslation()
  return (
    <Select value={i18n.language} onValueChange={(v) => onChange(v as Language)}>
      <SelectTrigger size="sm" aria-label={t('userMenu.language')} className={cn('gap-1.5', className)}>
        <Languages className="size-3.5 opacity-60" />
        <SelectValue />
      </SelectTrigger>
      <SelectContent align="end">
        {LANGUAGES.map((l) => (
          <SelectItem key={l} value={l}>
            {LANGUAGE_NAMES[l]}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  )
}
