import '@testing-library/jest-dom/vitest'

// jsdom has no layout; Radix switches and checkboxes measure themselves inside forms.
globalThis.ResizeObserver ??= class {
  observe() {}
  unobserve() {}
  disconnect() {}
}
