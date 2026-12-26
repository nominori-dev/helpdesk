import { useTranslation } from 'react-i18next'
import { ProjectAccess } from '@/components/project-access'
import { Checkbox } from '@/components/ui/checkbox'
import { Label } from '@/components/ui/label'
import type { ScopeDto } from '@/lib/api/generated/model'

/** What an agent may do and where: null projects means every project, including future ones. */
export interface Grant {
  scopes: string[]
  projectIds: number[] | null
}

export const grantValid = (g: Grant) => g.scopes.length > 0 && (g.projectIds === null || g.projectIds.length > 0)

/** Scope checkboxes and a project choice (all projects, or some), shared by token creation and the consent page. */
export function ScopePicker({ scopes, value, onChange, idPrefix }: {
  scopes: ScopeDto[]
  value: Grant
  onChange: (g: Grant) => void
  idPrefix: string
}) {
  const { t } = useTranslation(['agents'])
  const toggle = <T,>(list: T[], item: T, on: boolean) => (on ? [...list, item] : list.filter((x) => x !== item))

  return (
    <div className="grid gap-5">
      <fieldset className="grid gap-2.5">
        <legend className="mb-2 text-sm font-medium">{t('agents:grant.scopes')}</legend>
        {scopes.map((s) => (
          <div key={s.value} className="flex items-start gap-2.5">
            <Checkbox
              id={`${idPrefix}-scope-${s.value}`}
              checked={value.scopes.includes(s.value)}
              onCheckedChange={(c) => onChange({ ...value, scopes: toggle(value.scopes, s.value, c === true) })}
              className="mt-0.5"
            />
            <Label htmlFor={`${idPrefix}-scope-${s.value}`} className="grid gap-0.5 font-normal">
              <span className="font-mono text-[13px]">{s.value}</span>
              <span className="text-xs text-muted-foreground">{t(`agents:scope.${s.value.replace(':', '-')}`, { defaultValue: s.description })}</span>
            </Label>
          </div>
        ))}
      </fieldset>
      <ProjectAccess idPrefix={idPrefix} value={value.projectIds} onChange={(projectIds) => onChange({ ...value, projectIds })} />
    </div>
  )
}
