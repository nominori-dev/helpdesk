import { useTranslation } from 'react-i18next'
import { Checkbox } from '@/components/ui/checkbox'
import { Label } from '@/components/ui/label'
import type { ScopeDto } from '@/lib/api/generated/model'
import { useProjectList } from '@/lib/api/generated/project/project'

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
  const projects = useProjectList()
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
      <fieldset className="grid gap-2.5">
        <legend className="mb-2 text-sm font-medium">{t('agents:grant.projects')}</legend>
        <div className="flex items-center gap-2.5">
          <Checkbox
            id={`${idPrefix}-all-projects`}
            checked={value.projectIds === null}
            onCheckedChange={(c) => onChange({ ...value, projectIds: c === true ? null : [] })}
          />
          <Label htmlFor={`${idPrefix}-all-projects`} className="font-normal">{t('agents:grant.allProjects')}</Label>
        </div>
        {value.projectIds !== null && (
          <div className="ml-6 grid max-h-48 gap-2 overflow-y-auto">
            {(projects.data ?? []).map((p) => (
              <div key={p.id} className="flex items-center gap-2.5">
                <Checkbox
                  id={`${idPrefix}-project-${p.id}`}
                  checked={value.projectIds?.includes(p.id) ?? false}
                  onCheckedChange={(c) => onChange({ ...value, projectIds: toggle(value.projectIds ?? [], p.id, c === true) })}
                />
                <Label htmlFor={`${idPrefix}-project-${p.id}`} className="font-normal">{p.name}</Label>
              </div>
            ))}
            {value.projectIds.length === 0 && <p className="text-xs text-destructive">{t('agents:grant.pickProject')}</p>}
          </div>
        )}
      </fieldset>
    </div>
  )
}
