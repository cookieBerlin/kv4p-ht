#!/usr/bin/env bash
# Prints the text for "App Review Information → Notes" in App Store Connect: the Notes section of
# docs/apple/app-review-notes.md, with the address of the repository it is built from (ADR-0089).
# Usage: app-review-notes.sh
set -euo pipefail

cd "$(dirname "$0")/.."
repository=$(../tools/repository-url.sh)
awk '/^## / { notes = ($0 == "## Notes"); next } notes' ../docs/apple/app-review-notes.md |
  sed "s|{{repository}}|$repository|g" | sed '/./,$!d'
