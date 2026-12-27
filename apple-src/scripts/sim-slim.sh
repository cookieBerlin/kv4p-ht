#!/usr/bin/env bash
# Slims the simulators of the UI tests with SimSlim (ADR-0085): it turns off the background services that a simulator
# does not need for the tests, such as Siri, Spotlight indexing and widgets, from the next boot on. `off` turns them on
# again. Usage: scripts/sim-slim.sh on|off "<device>,<device>", where the device "Mac" is skipped. Each simulator must
# be shut down; it stays shut down.
#
# SimSlim is a pinned release, checked against its SHA-256 and kept under .build/simslim. A new release changes only
# `version` and `sha256`.
set -euo pipefail

version=0.19.0
sha256=62df7aab1f5800688a030920f208265832a15face4f1ee230b1d4b0dfb45b92f

mode="$1"
IFS=',' read -r -a devices <<< "$2"
case "$mode" in
  on) arguments=(on --no-boot) action=slims ;;
  off) arguments=(off --preserve-boot-state) action=restores ;;
  *) echo "sim-slim: unknown mode $mode, use on or off" >&2; exit 2 ;;
esac
# shellcheck source=simulators.sh
source "$(dirname "$0")/simulators.sh"

dir=.build/simslim/$version
simslim=$dir/simslim
if [ ! -x "$simslim" ]; then
  mkdir -p "$dir"
  archive=$dir/simslim.tar.gz
  curl --fail --silent --show-error --location --output "$archive" \
    "https://github.com/MobAI-App/simslim/releases/download/v$version/simslim-v$version-macos-arm64.tar.gz"
  if ! echo "$sha256  $archive" | shasum --algorithm 256 --check --status; then
    rm -f "$archive"
    echo "sim-slim: the download of SimSlim $version does not match its pinned SHA-256" >&2
    exit 1
  fi
  tar -xzf "$archive" -C "$dir" simslim
  rm "$archive"
fi

for device in "${devices[@]}"; do
  [ "$device" = Mac ] && continue
  udid=$(simulator "$device")
  if [ -z "$udid" ]; then
    echo "sim-slim: no simulator named $device" >&2
    exit 1
  fi
  if xcrun simctl list devices booted | grep -q "$udid"; then
    echo "sim-slim: $device is booted, shut it down first: xcrun simctl shutdown $udid" >&2
    exit 1
  fi
  echo "sim-slim: $action $device ($udid)"
  "$simslim" "${arguments[@]}" "$udid"
done
