#!/usr/bin/env bash
# The address of the repository a build ran in, which every link of the apps and their documents to this project
# follows (docs/apple/adr/0089-links-follow-the-building-repository.md). The only place with that rule: the Gradle
# build, the Xcode build and the scripts all call it. The first of these that is plausible counts:
#   1. KV4P_REPOSITORY_URL, https://<host>/<owner>/<name>, to build from a source archive or another server
#   2. GITHUB_SERVER_URL and GITHUB_REPOSITORY, set in GitHub Actions
#   3. the origin remote of this checkout, if it is on github.com (or a local git proxy for it)
#   4. the original project
# The output never holds a user name, a password or anything else about the build machine, and a refused value is
# never printed.
# Usage: repository-url.sh          prints https://<host>/<owner>/<name>
#        repository-url.sh pages    prints the address of its GitHub Pages website (github.com only)
set -euo pipefail
export LC_ALL=C
# An exported CDPATH would make `cd` find, and print, another folder for a relative call.
unset CDPATH

fallback=https://github.com/VanceVagell/kv4p-ht
host_pattern='[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?'
octet='(25[0-5]|2[0-4][0-9]|1?[0-9]?[0-9])'

refused=

warn() { echo "repository-url: $1" >&2; }

# Prints "<owner>/<name>" without .git, or fails unless both are plausible names.
slug() {
  local path="${1%/}"
  path="${path%.git}"
  [[ "$path" =~ ^[A-Za-z0-9_][A-Za-z0-9_-]{0,38}/[A-Za-z0-9._-]{1,100}$ ]] || return 1
  [[ "${path#*/}" != . && "${path#*/}" != .. ]] || return 1
  printf '%s' "$path"
}

from_override() {
  local value="${KV4P_REPOSITORY_URL:-}" path
  [[ -n "$value" ]] || return 1
  if [[ "$value" =~ ^https://($host_pattern)/(.*)$ ]]; then
    local host="${BASH_REMATCH[1]}"
    if path=$(slug "${BASH_REMATCH[3]}"); then
      echo "https://$host/$path"
      return
    fi
  fi
  warn "KV4P_REPOSITORY_URL is not https://<host>/<owner>/<name>: ignored"
  return 1
}

from_actions() {
  local server="${GITHUB_SERVER_URL:-https://github.com}" value="${GITHUB_REPOSITORY:-}" path
  [[ -n "$value" ]] || return 1
  if [[ "$server" =~ ^https://$host_pattern$ ]] && path=$(slug "$value") && [[ "$path" == "$value" ]]; then
    echo "$server/$path"
    return
  fi
  warn "GITHUB_SERVER_URL and GITHUB_REPOSITORY are not an address: ignored"
  return 1
}

# The address on github.com of a remote in any of git's forms, or failure for anything else.
from_remote() {
  local remote="$1" authority host path local_proxy=
  if [[ "$remote" =~ ^(https?|ssh|git|git\+ssh)://([^/]*)/(.*)$ ]]; then
    authority="${BASH_REMATCH[2]}" path="${BASH_REMATCH[3]}"
    authority="${authority##*@}" # the user name and the token
    if [[ "$authority" == \[* ]]; then
      host="${authority%%]*}]"
    else
      host="${authority%%:*}"
    fi
  elif [[ "$remote" =~ ^([^/:@]+@)?([^/:@]+):/?([^/].*)$ ]]; then
    host="${BASH_REMATCH[2]}" path="${BASH_REMATCH[3]}"
  else
    return 1
  fi
  host=$(printf '%s' "$host" | tr '[:upper:]' '[:lower:]')
  case "$host" in
    github.com | www.github.com | ssh.github.com) ;;
    localhost | \[::1\]) local_proxy=1 ;;
    *)
      [[ "$host" =~ ^127\.$octet\.$octet\.$octet$ ]] || return 1
      local_proxy=1
      ;;
  esac
  if [[ -n "$local_proxy" ]]; then
    # Only a proxy that says so in its path: http://127.0.0.1:<port>/git/<owner>/<name>.
    [[ "$path" == git/* ]] || return 1
    path="${path#git/}"
  fi
  path=$(slug "$path") || return 1
  echo "https://github.com/$path"
}

from_origin() {
  # Only the checkout this script is part of: a source archive inside another repository has no origin of its own.
  local root remote
  root="$(cd "$(dirname "$0")/.." && pwd)"
  [[ -e "$root/.git" ]] || return 1
  # git reads nothing from a checkout of another user, as in a container; say why there is no origin.
  if [[ "$(git -C "$root" rev-parse --git-dir 2>&1)" == *"dubious ownership"* ]]; then
    refused=1
    return 1
  fi
  # As configured, then as git resolves it (url.<base>.insteadOf).
  remote=$(git -C "$root" config --get remote.origin.url 2>/dev/null) && from_remote "$remote" && return
  remote=$(git -C "$root" remote get-url origin 2>/dev/null) && from_remote "$remote" && return
  return 1
}

repository_url() {
  from_override || from_actions || from_origin || {
    local reason="no plausible origin"
    if [[ -n "$refused" ]]; then
      reason="git refuses this checkout (dubious ownership; see git config safe.directory)"
    fi
    warn "$reason: the links lead to the original project; set KV4P_REPOSITORY_URL to change that"
    echo "$fallback"
  }
}

case "${1:-}" in
  "") repository_url ;;
  pages)
    url=$(repository_url)
    if [[ "$url" != https://github.com/* ]]; then
      warn "the website address is only known for github.com"
      exit 1
    fi
    path="${url#https://github.com/}"
    owner=$(printf '%s' "${path%/*}" | tr '[:upper:]' '[:lower:]')
    name="${path#*/}"
    if [[ "$(printf '%s' "$name" | tr '[:upper:]' '[:lower:]')" == "$owner.github.io" ]]; then
      echo "https://$owner.github.io/"
    else
      echo "https://$owner.github.io/$name/"
    fi
    ;;
  *)
    echo "usage: repository-url.sh [pages]" >&2
    exit 2
    ;;
esac
