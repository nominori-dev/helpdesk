// Apply the stored theme before first paint so there is no light/dark flash. A file, not an inline script, so the
// Content-Security-Policy can forbid inline scripts (ADR-0007: the browser vault relies on that).
try {
  const t = localStorage.getItem('helpdesk.theme') || 'system'
  const dark = t === 'dark' || (t === 'system' && matchMedia('(prefers-color-scheme: dark)').matches)
  document.documentElement.classList.toggle('dark', dark)
} catch {}
