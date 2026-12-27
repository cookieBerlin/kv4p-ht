#!/usr/bin/env bash
# Publishes what sideload.sh built as the rolling pre-release TAG (ADR-0083), the source last, as it points to the
# IPA; the IPAs of earlier builds go but for the one before. Needs TAG and what publish-rolling-release.sh needs.
# Usage: sideload-publish.sh (run by `make sideload-publish`)
set -euo pipefail

cd "$(dirname "$0")/.."
tag="${TAG:?sideload-publish: set TAG}"
dist=.build/sideload/dist
source_url="https://github.com/$GITHUB_REPOSITORY/releases/download/$tag/apps.json"
cat >.build/sideload/release-notes.md <<NOTES
Pocket Ham for iPhone and iPad (iOS 27 or later), unsigned, for sideloading. Without iCloud sync.

Add this source in SideInstaller, SideStore or AltStore:

    $source_url

See the installation section of docs/apple/manual.md.
NOTES
PRUNE_PATTERN='^KV4PHT-[0-9.]+\.ipa$' ../.github/scripts/publish-rolling-release.sh "$tag" "iOS sideload (${GITHUB_SHA::7})" .build/sideload/release-notes.md \
  "$dist"/KV4PHT-*.ipa "$dist/icon.png" "$dist/apps.json"
