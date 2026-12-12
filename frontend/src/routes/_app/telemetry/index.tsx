import { createFileRoute } from '@tanstack/react-router'
import { TelemetrySourcesPage } from '@/features/telemetry/sources-page'

export const Route = createFileRoute('/_app/telemetry/')({
  component: TelemetrySourcesPage,
})
