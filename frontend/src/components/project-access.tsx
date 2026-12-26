import { useTranslation } from 'react-i18next'
import { Checkbox } from '@/components/ui/checkbox'
import { Label } from '@/components/ui/label'
import { useProjectList } from '@/lib/api/generated/project/project'

/** All projects (null, including future ones) or some of them; for AI agents and plugins. */
export function ProjectAccess({ value, onChange, idPrefix }: {
  value: number[] | null
  onChange: (projectIds: number[] | null) => void
  idPrefix: string
}) {
  const { t } = useTranslation(['agents'])
  const projects = useProjectList()
  return (
    <fieldset className="grid gap-2.5">
      <legend className="mb-2 text-sm font-medium">{t('agents:grant.projects')}</legend>
      <div className="flex items-center gap-2.5">
        <Checkbox id={`${idPrefix}-all-projects`} checked={value === null} onCheckedChange={(c) => onChange(c === true ? null : [])} />
        <Label htmlFor={`${idPrefix}-all-projects`} className="font-normal">{t('agents:grant.allProjects')}</Label>
      </div>
      {value !== null && (
        <div className="ml-6 grid max-h-48 gap-2 overflow-y-auto">
          {(projects.data ?? []).map((p) => (
            <div key={p.id} className="flex items-center gap-2.5">
              <Checkbox
                id={`${idPrefix}-project-${p.id}`}
                checked={value.includes(p.id)}
                onCheckedChange={(c) => onChange(c === true ? [...value, p.id] : value.filter((x) => x !== p.id))}
              />
              <Label htmlFor={`${idPrefix}-project-${p.id}`} className="font-normal">{p.name}</Label>
            </div>
          ))}
          {value.length === 0 && <p className="text-xs text-destructive">{t('agents:grant.pickProject')}</p>}
        </div>
      )}
    </fieldset>
  )
}
