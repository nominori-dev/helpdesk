# Introduction

Helpdesk collects bug reports from your apps, routes them by project, and runs a per-project pipeline (GitHub
issue, GitLab issue, custom HTTP request) with an anonymised markdown summary.

It has two parts, deployed together:

- **Backend**: Kotlin and Spring Boot with MySQL. It serves only APIs: the **public API** (`/api/v1`) that your apps
  send reports to with a project API key, and the **internal API** (`/internal/api`) for the admin UI, on its own
  port ([ADR-0001](../adr/0001-split-public-and-internal-api.md)).
- **Admin UI**: a React app behind nginx, reachable only from your internal network. It is where you triage
  reports, edit pipelines and manage connections and users.

## First steps

1. [Deploy](deployment.md) the stack and sign in to the admin UI with the bootstrap admin from `.env`.
   Change its password under **Settings**.
2. **Projects** → *New project*, and copy the API key: it is shown once. Rotate the **Default** project's key to
   get one for it.
3. **Connections** → add GitHub, GitLab or custom HTTP credentials. They are encrypted at rest and never shown
   again.
   [Plugins](plugins.md) add other systems.
4. **Projects → Pipeline** → add steps that use those connections. *Test* sends a real request.
5. [Send a report](sending-reports.md) from your app.

## Security notes

Passwords use Spring's delegating encoder (BCrypt). API keys are stored as SHA-256 hashes. Connection secrets
are encrypted with AES-256-GCM using `HELPDESK_SECRET_KEY`. The anonymiser is rule-based (emails, IPs, tokens,
user paths, credentials in text): review summaries for your own data patterns.
