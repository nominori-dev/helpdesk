import type { ProjectsSpecView } from '@/lib/api/generated/model'

/** Cards of a collection page: a grid that drops to one column on phones, or a list. */
export const collectionGrid = (view: ProjectsSpecView) => (view === 'LIST' ? 'grid gap-2' : 'grid gap-3 sm:grid-cols-2 lg:grid-cols-3')
