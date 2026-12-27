#!/usr/bin/env bash
# Builds the iOS app for sideloading (ADR-0083): a Release build for devices, unsigned and without iCloud, packed into
# an IPA, with the source JSON that SideStore, AltStore and SideInstaller read. Everything to publish goes to
# .build/sideload/dist: KV4PHT-<build>.ipa, apps.json and icon.png. The version is that of sideload-version.sh.
#   TAG           the GitHub release that holds those files (required)
#   REPOSITORY    owner/name on GitHub; default: that of the building repository (../tools/repository-url.sh)
#   BUILD_NUMBER  default: the UTC time, so that every build is newer than the one before
# Usage: sideload.sh (run by `make sideload`)
set -euo pipefail

cd "$(dirname "$0")/.."
tag="${TAG:?sideload: set TAG}"
if [[ -n "${REPOSITORY:-}" ]]; then
  export KV4P_REPOSITORY_URL="https://github.com/$REPOSITORY"
fi
# The app's links and the source's addresses name the same repository (ADR-0089).
repository=$(../tools/repository-url.sh)
# The rule ignores a value it refuses; here that must not publish for another repository.
if [[ -n "${REPOSITORY:-}" && "$repository" != "https://github.com/$REPOSITORY" ]]; then
  echo "sideload: REPOSITORY is not owner/name" >&2
  exit 1
fi
export KV4P_REPOSITORY_URL="$repository"

out=.build/sideload
rm -rf "$out"
mkdir -p "$out/dist" "$out/Payload"
build="${BUILD_NUMBER:-$(date -u +%Y%m%d.%H%M)}"
now=$(date -u +%Y-%m-%dT%H:%M:%SZ)
commit=$(git rev-parse --short=7 HEAD)
[[ -z "$(git status --porcelain)" ]] || commit="$commit-dirty"

# As for TestFlight, Unreleased becomes the section of this build, which the app bundles (ADR-0069); the file is put
# back, as these builds are not recorded in the repository.
changelog=App/KV4PHT/CHANGELOG.md
version=$(scripts/sideload-version.sh)
cp "$changelog" "$out/CHANGELOG.md.saved"
trap 'mv "$out/CHANGELOG.md.saved" "$changelog"' EXIT
scripts/changelog-release.sh "$changelog" "$version" "$build" "${now%T*}"
{
  echo "Built from commit $commit."
  awk -v build="($build)" '/^## / { found = index($0, build) > 0; next } found' "$changelog"
} >"$out/notes.md"

xcodebuild build -quiet -project App/KV4PHT.xcodeproj -scheme KV4PHT -configuration Release \
  -destination 'generic/platform=iOS' -derivedDataPath "$out/derived" -xcconfig Config/Sideload.xcconfig \
  CODE_SIGNING_ALLOWED=NO MARKETING_VERSION="$version" CURRENT_PROJECT_VERSION="$build" KV4P_COMMIT="$commit"

app="$out/derived/Build/Products/Release-iphoneos/KV4PHT.app"
scripts/app-plist-check.sh "$app" "$commit"
# codesign fails on an unsigned app, which has no entitlements to begin with.
entitlements=$(codesign -d --entitlements - "$app" 2>/dev/null || true)
if grep -qE 'icloud|ubiquity|aps-environment' <<<"$entitlements"; then
  echo "sideload: $app has iCloud or push entitlements" >&2
  exit 1
fi

cp -R "$app" "$out/Payload/"
# The build in the name: the source never points to a file that a later build replaces.
ipa="KV4PHT-$build.ipa"
(cd "$out" && zip -qry "dist/$ipa" Payload)
cp App/KV4PHT/Assets.xcassets/AppIcon.appiconset/AppIcon.png "$out/dist/icon.png"
scripts/sideload-source.py --ipa "$out/dist/$ipa" --repository-url "$repository" --tag "$tag" --date "$now" \
  --notes "$out/notes.md" --output "$out/dist/apps.json"
echo "sideload: the source will be $repository/releases/download/$tag/apps.json"
