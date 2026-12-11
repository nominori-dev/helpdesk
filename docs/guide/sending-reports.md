# Sending reports

Apps send reports to the public API with the project's API key in the `X-Api-Key` header. The full request and
response format is in the [public API reference](../reference/api.md).

```bash
curl -X POST https://helpdesk.example.com/api/v1/reports \
  -H 'Content-Type: application/json' -H 'X-Api-Key: hd_...' \
  -d '{"projectName":"MyApp","title":"Crash on save","severity":"HIGH","appVersion":"1.4.2",
       "os":"macOS 15","stackTrace":"...","reproSteps":"1. ...","metadata":{"locale":"en-US"}}'
```

The API answers `202 Accepted` with the report id; the pipeline runs in the background. Request bodies are limited to
512 KB (stack traces to 100,000 characters), and repeated bad keys from one address are throttled with `429`.

## Routing

- A project's key delivers to that project if `projectName` matches it. Otherwise the report goes to **Default**
  with status `MANUAL`.
- The Default project's key may deliver to any existing project by name.
- In the admin UI, open a Default report and move it to a project to run that project's pipeline.

## Custom HTTP templates

A custom HTTP step's URL and body may use these placeholders:

```
{{report.title}} {{report.description}} {{report.severity}} {{report.app_version}} {{report.os}}
{{report.stack_trace}} {{report.repro_steps}} {{report.project}} {{summary}}
{{steps.github.url}} {{steps.gitlab.url}}
```

Values are anonymised and JSON-escaped automatically. `steps.*.url` holds the issue URL created by an earlier step
of the same run.
