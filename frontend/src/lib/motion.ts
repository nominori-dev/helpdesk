import type { Transition } from 'motion/react'

/** Motion tokens (docs/development/frontend-design.md §4). Tune here, not in components. */
export const spring = {
  /** Hover, toggles, badges. */
  ui: { type: 'spring', stiffness: 500, damping: 40 } satisfies Transition,
  /** Rows and cards moving to new positions. */
  layout: { type: 'spring', stiffness: 400, damping: 35 } satisfies Transition,
  /** Dragged items settling into their slot. */
  settle: { type: 'spring', stiffness: 600, damping: 45 } satisfies Transition,
}

export const ease = {
  out: [0.16, 1, 0.3, 1] as const,
}

/** Incoming page: fade + rise 8px over 200ms. */
export const pageEnter = {
  initial: { opacity: 0, y: 8 },
  animate: { opacity: 1, y: 0 },
  transition: { duration: 0.2, ease: ease.out },
}

/** List items entering / leaving. */
export const listItem = {
  initial: { opacity: 0, y: 4 },
  animate: { opacity: 1, y: 0 },
  exit: { opacity: 0, transition: { duration: 0.12 } },
}

/** Popovers, dialogs, menus. */
export const pop = {
  initial: { opacity: 0, scale: 0.96 },
  animate: { opacity: 1, scale: 1 },
  exit: { opacity: 0, scale: 0.96 },
  transition: { duration: 0.18, ease: ease.out },
}
