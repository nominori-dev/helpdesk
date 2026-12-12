import { createFileRoute } from '@tanstack/react-router'
import { TelemetryLivePage } from '@/features/telemetry/live-page'

export const Route = createFileRoute('/_app/telemetry/$id')({
  component: function TelemetryLive() {
    const { id } = Route.useParams()
    return <TelemetryLivePage key={id} id={Number(id)} />
  },
})
