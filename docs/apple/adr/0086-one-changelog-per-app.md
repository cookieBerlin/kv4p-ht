# ADR-0086: One changelog per app

- **Status:** Proposed
- **Date:** 2026-12-27

## Context

[ADR-0069](0069-changelog.md) keeps the changelog of the Apple app. The Android app now shows what is new too
([ADR-0082](0082-feature-parity-with-android.md)), has its own versions and does not get every change at the same
time, so one file for both would tell its users of things they do not have.

## Decision

- **One changelog per app.** Android's is `android-src/KV4PHT/app/src/main/assets/CHANGELOG.md`, bundled as an
  asset, in the form of ADR-0069: *Unreleased* on top, grouped as *Added*, *Changed* and *Fixed*.
- **Entries:** every pull request with a change that Android users notice adds it under *Unreleased*.
- **Release:** the pull request that raises `versionName` in `app/build.gradle` renames *Unreleased* to
  `## <versionName> – <date>` and puts an empty *Unreleased* above it.
- **In the app:** *What's new* shows the whole file. At the first start of a new `versionName`, the app offers that
  version's section once; after the first installation it offers nothing. A build between two versions has no
  section of its own and offers nothing.

## Consequences

- The builds from `main` carry the same `versionName` until it is raised; their users find new entries under
  *Unreleased* in *What's new*, without being asked.
- A user who updates from a build older than this decision is offered nothing once.
