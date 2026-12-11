import { LayoutGroup, motion } from 'motion/react'
import { useId } from 'react'
import { spring } from '@/lib/motion'
import { cn } from '@/lib/utils'

/** Vercel-style tab row with a sliding underline. Controlled; the caller keeps the value (usually in the URL). */
export function UnderlineTabs<T extends string>({ value, onChange, tabs, className }: {
  value: T
  onChange: (value: T) => void
  tabs: { value: T; label: string }[]
  className?: string
}) {
  const id = useId()
  return (
    <div role="tablist" className={cn('mb-6 flex gap-1 border-b', className)}>
      <LayoutGroup id={id}>
        {tabs.map((tab) => {
          const active = tab.value === value
          return (
            <button
              key={tab.value}
              type="button"
              role="tab"
              aria-selected={active}
              onClick={() => onChange(tab.value)}
              className={cn('relative px-3 py-2.5 text-[13px] transition-colors', active ? 'text-foreground' : 'text-muted-foreground hover:text-foreground')}
            >
              {tab.label}
              {active && <motion.span layoutId="tab-underline" transition={spring.layout} className="absolute inset-x-2 -bottom-px h-0.5 rounded-full bg-foreground" />}
            </button>
          )
        })}
      </LayoutGroup>
    </div>
  )
}
