/** Everything a layout can arrange is named with the texts of its own page. */
export const CUSTOMIZE_NS = ['layout', 'common', 'reports', 'settings', 'vault', 'agents', 'telemetry'] as const
export type CustomizeNs = typeof CUSTOMIZE_NS
