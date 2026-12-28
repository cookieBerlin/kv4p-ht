# ADR-0083: Sideloading the iOS app

- **Status:** Accepted
- **Date:** 2026-12-27

## Context

[ADR-0036](0036-no-distribution-outside-app-store.md) lets the app reach users
through App Store Connect only. This fork has no Apple developer team for its
own TestFlight builds, and its maintainer wants to install its builds of the iOS
app. A sideloading tool such as SideInstaller, SideStore or AltStore signs an
unsigned IPA with the user's own Apple ID, and reads a *source*: a JSON file in
the AltStore format that names the app, its versions and where to download them.

With a free Apple ID, the signature has no iCloud or push entitlements, the
bundle identifier gets the user's team appended, and the app expires after
seven days unless it is refreshed. Creating a CloudKit container without the
entitlement crashes.

## Considered options

1. **TestFlight only** (ADR-0036): needs a paid developer account and review.
2. **Sideloading an unsigned IPA with a source**: no account or secret for the
   fork; each user signs it themselves. No iCloud.
3. **A second Xcode target without iCloud:** no switch at run time, but every
   project setting and source file is listed twice.

## Decision

Option 2, for iOS and iPadOS in this fork only. It supersedes ADR-0036 in that
one point; ADR-0036 stays in force for the Mac and for the original Apple app.

- `make sideload` builds the Release configuration for devices without signing,
  with `Config/Sideload.xcconfig` on top, and packs the IPA and the source.
- That xcconfig sets `KV4P_ICLOUD = NO`, which reaches the app as `KV4PICloud`
  in its Info.plist, and empties the entitlements. `ICloudAvailability` in
  `KV4PPersistence` is the one place that reads it: without iCloud, neither the
  key-value store nor anything of CloudKit is created, the memory store does not
  sync, and the settings say that sync is not part of this version. The other
  builds are unchanged.
- Nothing relies on the bundle identifier or the team, which the sideloader
  changes. The background modes are Info.plist entries and need no entitlement.
- The script `scripts/sideload-source.py` takes the version, the build, the
  minimum iOS version and the privacy texts from the Info.plist inside the IPA.
- SideStore compares only the version, so each published build has its own:
  major and minor of `Version.xcconfig`, then the number of the workflow run.
  The build number is the UTC time. TestFlight versions are unchanged.
- GitHub Actions publishes the IPA, the icon and the source from `main` as the
  rolling pre-release `ios-sideload`, so the source keeps its URL. The IPA has
  the build in its name and goes up before the source; the one before stays.
  Nothing is published unless the built commit is still the head of `main`.

## Consequences

- Anyone can install the fork's iOS builds, without review, and has to refresh
  them every seven days with a free Apple ID.
- A commit that reaches `main` while a build runs stops that build from being
  published; a manual run of the workflow publishes then.
- The run number starts anew if the workflow file is renamed; the minor version
  must rise then.
- No iCloud sync in these builds. The sideloaded app is another app than the
  TestFlight one, with its own data.
- New features that need an entitlement must check what the build has.
- The source format is AltStore's; a change in what a sideloading tool accepts
  has to be followed here.
