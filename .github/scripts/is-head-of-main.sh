#!/usr/bin/env bash
# Prints "true" if GITHUB_SHA is still the head of main, else "false": a run of an older commit, such as a re-run,
# must not publish its build as the newest. Needs gh with GH_TOKEN, GITHUB_REPOSITORY and GITHUB_SHA.
set -euo pipefail

head=$(gh api "repos/$GITHUB_REPOSITORY/git/ref/heads/main" --jq .object.sha)
if [[ "$head" == "$GITHUB_SHA" ]]; then echo true; else echo false; fi
