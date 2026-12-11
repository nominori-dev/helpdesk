# Releasing

## Version numbers

`YYYY.M.N`, in the spirit of JetBrains' year-based versions: the release year, the month (no leading zero), and the
number of the release within that month. The first release of December 2026 is `2026.12.1`, the next one
`2026.12.2`, the first in January `2027.1.1`. Tags are `v2026.12.1`. The numbers sort correctly as SemVer.

[VERSION](https://github.com/nominori-dev/helpdesk/blob/master/VERSION) is the single source: Gradle reads it (jar name, `/actuator/info`, OpenAPI documents), the
frontend build shows it in the user menu, and the release workflow checks that the tag matches it.

## Steps

1. On an up-to-date `master` with a green CI, list the user-visible changes under `## [Unreleased]` in
   [CHANGELOG.md](../changelog.md).
2. Prepare the release. The script picks the next number for the current month, or takes one as an argument:

   ```bash
   scripts/release.sh            # e.g. 2026.12.2
   scripts/release.sh 2026.12.2
   ```

   It writes the version to `VERSION`, `frontend/package.json` and `.env.example`, dates the changelog section,
   commits `chore(release): v…` and creates the tag. Nothing is pushed.
3. Publish:

   ```bash
   git push origin master v2026.12.2
   ```

   The [release workflow](https://github.com/nominori-dev/helpdesk/blob/master/.github/workflows/release.yml) runs the tests, pushes
   `ghcr.io/nominori-dev/helpdesk-{backend,frontend}:<version>` (and `:latest`) for amd64 and arm64, and creates
   the GitHub release with the changelog section as notes.
4. Deploy: [Deployment → Upgrade](../guide/deployment.md#upgrade).

Undo a release that was not pushed yet: `git tag -d v2026.12.2 && git reset --hard HEAD~1`.
