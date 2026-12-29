#!/usr/bin/env bash
# Prints "true" if <ref> is a branch with an open pull request in <owner/name>, whose own run of the workflow then
# checks the same commit, else "false" (ADR-0093). Never "true" for main, and "false" if GitHub does not answer, so
# that the jobs run rather than being skipped by mistake. Needs `gh` with GH_TOKEN.
# Usage: pull-request-covers.sh <owner/name> <ref>
set -euo pipefail

repository="$1"
branch="${2#refs/heads/}"
if [[ "$branch" == "$2" || "$branch" == main ]]; then
  echo false
  exit 0
fi

if answer=$(gh api --method GET "repos/$repository/pulls" -f state=open -f head="${repository%%/*}:$branch" \
  --jq 'length > 0') && [[ "$answer" == true ]]; then
  echo true
else
  echo false
fi
