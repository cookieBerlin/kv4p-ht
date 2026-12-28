#!/usr/bin/env bash
# Signs dist-android/kv4p-ht-unsigned.apk, which build-android-apk.sh built, as kv4p-ht.apk and writes SHA256SUMS.
# Runs apart from the build, as only it gets the keystore:
#   ANDROID_KEYSTORE_BASE64    the keystore, base64 encoded
#   ANDROID_KEYSTORE_PASSWORD  ANDROID_KEY_ALIAS  ANDROID_KEY_PASSWORD
# Needs Java and ANDROID_HOME.
# Usage: sign-android-apk.sh
set -euo pipefail

: "${ANDROID_KEYSTORE_BASE64:?}" "${ANDROID_KEYSTORE_PASSWORD:?}" "${ANDROID_KEY_ALIAS:?}" "${ANDROID_KEY_PASSWORD:?}"
cd "$(dirname "$0")/../../dist-android"
tools=$(find "${ANDROID_HOME:?}/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)
keystore=$(mktemp)
trap 'rm -f "$keystore"' EXIT
base64 -d <<<"$ANDROID_KEYSTORE_BASE64" >"$keystore"
"$tools/zipalign" -f -p 4 kv4p-ht-unsigned.apk kv4p-ht.apk
# The passwords are read from the environment, so that they do not show in the process list.
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$ANDROID_KEY_ALIAS" \
  --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD kv4p-ht.apk
"$tools/apksigner" verify kv4p-ht.apk
rm -f kv4p-ht.apk.idsig kv4p-ht-unsigned.apk
sha256sum kv4p-ht.apk >SHA256SUMS
echo "sign-android-apk: signed"
