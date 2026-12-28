# ADR-0082: Feature parity with the Android app

- **Status:** Accepted
- **Date:** 2026-12-27

## Context

This fork builds both apps. They have drifted apart: each has features the other lacks.
Feedback from operators applies to both. Until now `android-src/` was read-only, so
parity was only possible in one direction.

## Decision

- Both apps offer the same features wherever the platform allows it. A user-visible
  feature is finished when both apps have it, or when
  [parity-plan.md](../parity-plan.md) records why one of them cannot.
- The Android app may be changed in this fork. The firmware stays identical to the
  original project and changes only by merging `upstream/main`.
- Android sources that serve as the test oracle ([ADR-0004](0004-android-code-reuse.md),
  `tools/test-vectors/oracle-sources.txt`) change their behaviour only by merging
  `upstream/main`. Accessors that leave the vectors unchanged may be added.

## Consequences

- Merges from upstream can conflict in the Android app. New Android features therefore
  live in their own classes where possible, with small hooks in existing files.
- A problem that needs a firmware change is reported upstream, not fixed here.
