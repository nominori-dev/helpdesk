import { defineConfig } from 'orval'

// Input is written by the backend test OpenApiExportTest (run `./gradlew test --tests '*OpenApiExportTest'`).
export default defineConfig({
  helpdesk: {
    input: {
      target: '../build/openapi/internal.json',
      // Server-sent events are consumed with EventSource, not fetch.
      filters: { mode: 'exclude', tags: ['pipelineEvents'] },
    },
    output: {
      mode: 'tags-split',
      target: 'src/lib/api/generated',
      schemas: 'src/lib/api/generated/model',
      client: 'react-query',
      httpClient: 'fetch',
      clean: true,
      override: {
        mutator: { path: 'src/lib/api/http.ts', name: 'apiFetch' },
        // apiFetch returns the parsed body and throws ApiError, so responses are plain DTOs.
        fetch: { includeHttpResponseReturnType: false },
      },
    },
  },
})
