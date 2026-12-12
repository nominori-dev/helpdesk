# Issue status sync

When a pipeline step creates a GitHub or GitLab issue for a report, the two can stay in step:

| On GitHub / GitLab | In helpdesk |
|---|---|
| Issue closed (GitHub: as completed) | Report moves to **Resolved** |
| Issue closed as not planned (GitHub) | Report moves to **Closed** |
| Issue reopened | Report moves to **Open** |

| In helpdesk | On GitHub / GitLab |
|---|---|
| Report moved to **Resolved** | Issue closed (GitHub: as completed) |
| Report moved to **Closed** | Issue closed (GitHub: as not planned) |
| Report moved back to **Open** or **In progress** | Issue reopened |

The report page lists its linked issues and their last known state.

## Requirements

- GitHub or GitLab must reach the **public report API** (the port behind your TLS proxy). Set
  `HELPDESK_PUBLIC_URL` to its external address, e.g. `https://helpdesk.example.com`.
- The connection's token must be allowed to change issues (it already creates them). To register the webhook from
  helpdesk it also needs:
  - GitHub: **Webhooks: write**.
  - GitLab: the **Maintainer** role on the project.

## Turn it on

Open **Connections**, edit the GitHub or GitLab connection, and use **Status sync**:

- **Register webhook**: enter the repository (`owner/name`) or GitLab project (id or `group/project`). Helpdesk
  creates the webhook and, if the connection has no webhook secret yet, generates one. Repeat for each repository
  the connection creates issues in.
- **By hand**:
  1. Put a long random value in the connection's **Webhook secret** field.
  2. In GitHub (repository → Settings → Webhooks), add a webhook:
     - URL: the one shown under Status sync.
     - Content type: `application/json`.
     - Secret: the same value.
     - Events: **Issues** only.

     In GitLab (project → Settings → Webhooks), add the URL with the same value as **Secret token** and tick
     **Issues events**.

**Turn status sync off** clears the secret: deliveries are refused and board moves no longer change issues. Remove
the webhook in GitHub/GitLab as well.

## Notes

- Issues created before this feature are linked automatically on upgrade. Their state shows as unknown until the
  first webhook arrives.
- Moving a report between Open and In progress does not touch the issue.
- A failed update of an issue is logged by the backend and not retried; moving the report again retries it.
