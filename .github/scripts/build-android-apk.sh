#!/usr/bin/env bash
# Tests the Android app and builds the APK to install, into dist-android/ with SHA256SUMS and release notes.
# With a release keystore in the environment it builds and signs the release variant; without, the debug variant,
# signed with the repository's public debug key.
#   ANDROID_KEYSTORE_BASE64    the keystore, base64 encoded (optional; the other three then are required)
#   ANDROID_KEYSTORE_PASSWORD  ANDROID_KEY_ALIAS  ANDROID_KEY_PASSWORD
# Needs JDK 17 or later and ANDROID_HOME.
# Usage: build-android-apk.sh
set -euo pipefail

cd "$(dirname "$0")/../.."
out="$PWD/dist-android"
rm -rf "$out"
mkdir -p "$out"
apk="$out/kv4p-ht.apk"
commit=$(git rev-parse --short=7 HEAD)

if [[ -n "${ANDROID_KEYSTORE_BASE64:-}" ]]; then
  : "${ANDROID_KEYSTORE_PASSWORD:?}" "${ANDROID_KEY_ALIAS:?}" "${ANDROID_KEY_PASSWORD:?}"
  variant=release
else
  variant=debug
fi

(cd android-src/KV4PHT && ./gradlew :app:testDebugUnitTest ":app:assemble${variant^}" --console=plain)

if [[ "$variant" == release ]]; then
  tools=$(find "${ANDROID_HOME:?}/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)
  keystore=$(mktemp)
  trap 'rm -f "$keystore"' EXIT
  base64 -d <<<"$ANDROID_KEYSTORE_BASE64" >"$keystore"
  "$tools/zipalign" -f -p 4 android-src/KV4PHT/app/build/outputs/apk/release/app-release-unsigned.apk "$apk"
  # The passwords are read from the environment, so that they do not show in the process list.
  "$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$ANDROID_KEY_ALIAS" \
    --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD "$apk"
  "$tools/apksigner" verify "$apk"
  rm -f "$apk.idsig"
  signing="Signed with the release key of this repository. Over a version signed with another key (a debug build of this
page or another source of the app), uninstall the app first."
else
  cp android-src/KV4PHT/app/build/outputs/apk/debug/app-debug.apk "$apk"
  signing="A debug build, signed with the public debug key of the repository. Over a version signed with another key,
such as the one from Google Play, uninstall the app first; uninstalling deletes its data."
fi

(cd "$out" && sha256sum kv4p-ht.apk >SHA256SUMS)
cat >"$out/release-notes.md" <<NOTES
The Android app built from commit $commit.

$signing
NOTES
echo "android-apk: $apk ($variant)"
