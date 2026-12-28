#!/usr/bin/env bash
# Fails unless the built app meets what it needs at run time and in App Store Connect:
# - iOS: background modes audio and bluetooth-central (ADR-0031);
# - an app icon, a privacy manifest and the export compliance answer (ADR-0033);
# - no nested resource bundles, because the App Store export does not sign them again (ADR-0033);
# - the address of the repository it was built from (ADR-0089);
# - a version of three numbers and, for a release, its commit (ADR-0037, ADR-0070).
# Usage: app-plist-check.sh <path to KV4PHT.app> [<commit>]
set -euo pipefail

app="$1"
fail() {
  echo "app-plist: $1" >&2
  exit 1
}

if [[ -d "$app/Contents" ]]; then
  plist="$app/Contents/Info.plist"
  resources="$app/Contents/Resources"
  icon_key=CFBundleIconName
else
  plist="$app/Info.plist"
  resources="$app"
  icon_key=CFBundleIcons.CFBundlePrimaryIcon.CFBundleIconName
  modes=$(plutil -extract UIBackgroundModes json -o - "$plist" 2>/dev/null || echo '[]')
  for mode in audio bluetooth-central location remote-notification; do
    jq -e --arg mode "$mode" 'index($mode) != null' <<<"$modes" >/dev/null || fail "UIBackgroundModes in $plist lacks $mode"
  done
fi
[[ "$(plutil -extract "$icon_key" raw -o - "$plist" 2>/dev/null)" == AppIcon ]] || fail "$plist has no app icon"
[[ -f "$resources/Assets.car" ]] || fail "$app has no compiled asset catalog"
# iOS 27 refuses an upload without a launch screen (ITMS-90870); the app's shows the colours and the radio of its icon.
if [[ "$plist" == "$app/Info.plist" ]]; then
  [[ "$(plutil -extract UILaunchScreen.UIImageName raw -o - "$plist" 2>/dev/null)" == LaunchLogo ]] ||
    fail "$plist has no launch screen with the logo"
  [[ "$(plutil -extract UILaunchScreen.UIColorName raw -o - "$plist" 2>/dev/null)" == LaunchBackground ]] ||
    fail "$plist has no launch screen with its colour"
fi
[[ "$(plutil -extract ITSAppUsesNonExemptEncryption raw -o - "$plist" 2>/dev/null)" == false ]] ||
  fail "$plist does not declare ITSAppUsesNonExemptEncryption = NO"
[[ -f "$resources/PrivacyInfo.xcprivacy" ]] || fail "$app has no privacy manifest"
plutil -lint -s "$resources/PrivacyInfo.xcprivacy" || fail "the privacy manifest is not a valid property list"
expected=$("$(dirname "$0")/../../tools/repository-url.sh")
[[ "$(cat "$resources/RepositoryURL.txt" 2>/dev/null)" == "$expected" ]] ||
  fail "$resources/RepositoryURL.txt does not name $expected"
nested=$(find "$resources" -name '*.bundle')
[[ -z "$nested" ]] || fail "$app has nested bundles: $nested"
version=$(plutil -extract CFBundleShortVersionString raw -o - "$plist" 2>/dev/null)
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || fail "$plist has the version \"$version\", not three numbers"
if [[ -n "${2:-}" ]]; then
  [[ "$(plutil -extract KV4PCommit raw -o - "$plist" 2>/dev/null)" == "$2" ]] || fail "$plist lacks the commit $2"
fi
echo "app-plist: ok"
