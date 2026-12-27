#!/usr/bin/env bash
# Tests the Android app and builds its APK into dist-android/, with release notes. It needs no secrets, so that Gradle,
# its plugins and the tests never see one.
#   ANDROID_RELEASE  "true": the release variant, unsigned, as kv4p-ht-unsigned.apk, for sign-android-apk.sh;
#                    otherwise the debug variant, signed with the repository's public debug key, with SHA256SUMS
# The versionCode rises with GITHUB_RUN_NUMBER. Needs JDK 17 or later and ANDROID_HOME.
# Usage: build-android-apk.sh
set -euo pipefail

cd "$(dirname "$0")/../.."
out="$PWD/dist-android"
rm -rf "$out"
mkdir -p "$out"
commit=$(git rev-parse --short=7 HEAD)

if [[ "${ANDROID_RELEASE:-}" == true ]]; then
  variant=release
else
  variant=debug
fi

(cd android-src/KV4PHT && ./gradlew :app:testDebugUnitTest ":app:assemble${variant^}" --console=plain \
  -PversionCodeOffset="${GITHUB_RUN_NUMBER:-0}")

if [[ "$variant" == release ]]; then
  cp android-src/KV4PHT/app/build/outputs/apk/release/app-release-unsigned.apk "$out/kv4p-ht-unsigned.apk"
  signing="Signed with the release key of this repository. Over a version signed with another key (a debug build of this
page or another source of the app), uninstall the app first."
else
  cp android-src/KV4PHT/app/build/outputs/apk/debug/app-debug.apk "$out/kv4p-ht.apk"
  (cd "$out" && sha256sum kv4p-ht.apk >SHA256SUMS)
  signing="A debug build, signed with the public debug key of the repository. Over a version signed with another key,
such as the one from Google Play, uninstall the app first; uninstalling deletes its data."
fi

cat >"$out/release-notes.md" <<NOTES
The Android app built from commit $commit.

$signing
NOTES
echo "android-apk: built the $variant variant into $out"
