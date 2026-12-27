#!/usr/bin/env bash
# Creates or updates a rolling pre-release: its tag moves to the built commit, and its assets are replaced under the
# same names, so that their download URLs stay the same. The assets are uploaded in the order given, so name last
# what points to the others. Needs gh with GH_TOKEN (contents: write), GITHUB_REPOSITORY and GITHUB_SHA.
# Usage: publish-rolling-release.sh <tag> <title> <notes-file> <asset>...
set -euo pipefail

tag="$1" title="$2" notes="$3"
shift 3

if gh release view "$tag" >/dev/null 2>&1; then
  gh api --method PATCH "repos/$GITHUB_REPOSITORY/git/refs/tags/$tag" -f sha="$GITHUB_SHA" -F force=true >/dev/null
  gh release edit "$tag" --title "$title" --notes-file "$notes" --prerelease
else
  gh release create "$tag" --title "$title" --notes-file "$notes" --prerelease --target "$GITHUB_SHA"
fi

for asset in "$@"; do
  gh release upload "$tag" "$asset" --clobber
done
