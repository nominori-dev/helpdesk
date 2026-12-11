#!/usr/bin/env bash
# Prepares a release: sets the version everywhere, dates the changelog, commits and tags. Never pushes.
#
#   scripts/release.sh            # next version for this month: YYYY.M.N (N = 1, 2, ... within the month)
#   scripts/release.sh 2026.12.2  # explicit version
#
# Then review and publish:  git push origin master v<version>
set -euo pipefail
cd "$(dirname "$0")/.."

die() { echo "release: $*" >&2; exit 1; }

[[ -z "$(git status --porcelain)" ]] || die "working tree is not clean"
[[ "$(git rev-parse --abbrev-ref HEAD)" == "master" ]] || die "release from master"

if [[ $# -ge 1 ]]; then
  version="$1"
else
  prefix="$(date +%Y).$((10#$(date +%m)))"
  last=$(git tag --list "v${prefix}.*" | sed "s/^v${prefix}\.//" | sort -n | tail -1)
  version="${prefix}.$(( ${last:-0} + 1 ))"
fi
[[ "$version" =~ ^[0-9]{4}\.(1[0-2]|[1-9])\.[1-9][0-9]*$ ]] || die "version must look like 2026.12.1 (YYYY.M.N), got '$version'"
tag="v$version"
git rev-parse -q --verify "refs/tags/$tag" >/dev/null && die "tag $tag already exists"
grep -q '^## \[Unreleased\]' CHANGELOG.md || die "CHANGELOG.md has no '## [Unreleased]' section"

echo "$version" > VERSION
node -e '
  const fs = require("fs"), v = process.argv[1]
  for (const f of ["frontend/package.json", "frontend/package-lock.json"]) {
    const d = JSON.parse(fs.readFileSync(f, "utf8"))
    d.version = v
    if (d.packages && d.packages[""]) d.packages[""].version = v
    fs.writeFileSync(f, JSON.stringify(d, null, 2) + "\n")
  }' "$version"
sed -i.bak "s/^HELPDESK_VERSION=.*/HELPDESK_VERSION=$version/" .env.example && rm .env.example.bak
perl -pi -e "s/^## \\[Unreleased\\]\$/## [Unreleased]\n\n## [$version] - $(date +%F)/" CHANGELOG.md

git add VERSION frontend/package.json frontend/package-lock.json .env.example CHANGELOG.md
git commit -q -m "chore(release): $tag"
git tag -a "$tag" -m "Helpdesk $version"
echo "Tagged $tag. Review, then publish with:  git push origin master $tag"
