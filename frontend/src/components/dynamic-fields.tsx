import { Eye, EyeOff } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { FormField } from '@/components/form-field'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'
import type { FieldSpec } from '@/lib/api/generated/model'

export type FieldValuesMap = Record<string, string>

/** Starting values for a field list: existing values, else each field's default. Secrets start blank. */
export function initialValues(fields: FieldSpec[], existing?: Record<string, string>): FieldValuesMap {
  return Object.fromEntries(fields.map((f) => [f.name, f.secret ? '' : (existing?.[f.name] ?? f.default ?? '')]))
}

/** Required-field check. A blank secret is fine when editing: the backend keeps the stored one. */
export function missingFields(fields: FieldSpec[], values: FieldValuesMap, editing: boolean): string[] {
  return fields.filter((f) => f.required && !(f.secret && editing) && !values[f.name]?.trim()).map((f) => f.name)
}

/** Form controls for a list of backend-described fields (connection and step settings). */
export function DynamicFields({ idPrefix, fields, values, onChange, editing, missing }: {
  idPrefix: string
  fields: FieldSpec[]
  values: FieldValuesMap
  onChange: (values: FieldValuesMap) => void
  editing: boolean
  missing: string[]
}) {
  const { t } = useTranslation()
  const [revealed, setRevealed] = useState<Record<string, boolean>>({})

  return (
    <div className="grid gap-4">
      {fields.map((f) => {
        const id = `${idPrefix}-${f.name}`
        const value = values[f.name] ?? ''
        const set = (v: string) => onChange({ ...values, [f.name]: v })
        const invalid = missing.includes(f.name)
        const label = (
          <>
            {f.label}
            {f.required && <span className="text-muted-foreground"> *</span>}
          </>
        )
        return (
          <FormField
            key={f.name}
            id={id}
            label={label}
            error={invalid ? t('form.required') : undefined}
            hint={f.secret && editing ? t('form.secretKept') : undefined}
          >
            {f.multiline ? (
              <Textarea id={id} value={value} placeholder={f.placeholder} aria-invalid={invalid} onChange={(e) => set(e.target.value)} className="min-h-24 font-mono text-xs" />
            ) : f.secret ? (
              <div className="relative">
                <Input
                  id={id}
                  type={revealed[f.name] ? 'text' : 'password'}
                  autoComplete="new-password"
                  value={value}
                  placeholder={editing ? '••••••••' : f.placeholder}
                  aria-invalid={invalid}
                  onChange={(e) => set(e.target.value)}
                  className="pr-9 font-mono"
                />
                <button
                  type="button"
                  aria-label={revealed[f.name] ? t('form.hide') : t('form.show')}
                  onClick={() => setRevealed((r) => ({ ...r, [f.name]: !r[f.name] }))}
                  className="absolute inset-y-0 right-0 grid w-9 place-items-center text-muted-foreground hover:text-foreground"
                >
                  {revealed[f.name] ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
                </button>
              </div>
            ) : (
              <Input id={id} value={value} placeholder={f.placeholder} aria-invalid={invalid} onChange={(e) => set(e.target.value)} />
            )}
          </FormField>
        )
      })}
    </div>
  )
}
