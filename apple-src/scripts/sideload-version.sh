#!/usr/bin/env bash
# The version of a sideload build (ADR-0083): major.minor of the app's version and, as the third part, the number of
# the GitHub Actions run, so that every published build is a newer version: SideStore compares only the version, not
# the build. A local build ends in 0.
# Usage: sideload-version.sh [<Version.xcconfig>]
set -euo pipefail

config="${1:-$(dirname "$0")/../Config/Version.xcconfig}"
base=$(sed -nE 's/^MARKETING_VERSION *= *([0-9]+\.[0-9]+).*/\1/p' "$config")
if [[ -z "$base" ]]; then
  echo "sideload-version: no MARKETING_VERSION in $config" >&2
  exit 1
fi
echo "$base.${GITHUB_RUN_NUMBER:-0}"
