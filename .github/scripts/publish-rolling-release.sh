#!/usr/bin/env bash
# Creates or updates a rolling pre-release: its tag moves to the built commit, and its assets are replaced under the
# same names, so that their download URLs stay the same. The assets are uploaded in the order given, so name last
# what points to the others. Publishes nothing unless the built commit is still the head of main.
#   PRUNE_PATTERN  optional regex of asset names that change with each build: after the upload, those matching it are
#                  deleted, but for the ones uploaded now and the one before (by name).
# Needs gh with GH_TOKEN (contents: write), GITHUB_REPOSITORY and GITHUB_SHA.
# Usage: publish-rolling-release.sh <tag> <title> <notes-file> <asset>...
set -euo pipefail

tag="$1" title="$2" notes="$3"
shift 3

is_head=$("$(dirname "$0")/is-head-of-main.sh")
if [[ "$is_head" != true ]]; then
  echo "::warning::publish: skipped, $GITHUB_SHA is no longer the head of main; run the workflow on main to publish"
  exit 0
fi

if gh release view "$tag" >/dev/null 2>&1; then
  gh api --method PATCH "repos/$GITHUB_REPOSITORY/git/refs/tags/$tag" -f sha="$GITHUB_SHA" -F force=true >/dev/null
  gh release edit "$tag" --title "$title" --notes-file "$notes" --prerelease
else
  gh release create "$tag" --title "$title" --notes-file "$notes" --prerelease --target "$GITHUB_SHA"
fi

for asset in "$@"; do
  gh release upload "$tag" "$asset" --clobber
done

if [[ -n "${PRUNE_PATTERN:-}" ]]; then
  uploaded=$(for asset in "$@"; do basename "$asset"; done)
  names=$(gh release view "$tag" --json assets --jq '.assets[].name')
  grep -E "$PRUNE_PATTERN" <<<"$names" | grep -vxF "$uploaded" | sort -r | tail -n +2 |
    while read -r old; do
      gh release delete-asset "$tag" "$old" --yes
    done || [[ $? == 1 ]] # grep finds nothing to prune
fi
