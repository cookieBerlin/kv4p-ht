# ADR-0084: One bundled firmware, version 19

- **Status:** Proposed
- **Date:** 2026-12-27
- **Supersedes:** [ADR-0049](0049-two-bundled-firmwares.md)

## Context

The upstream project moved from firmware 17 to 19. Version 19 has what the nightly build of 17 had and
this app needs (ADPCM voice, Bluetooth LE, FreeDV 2400B), and the Android app now ships and requires it.
The reason for bundling a second, nightly image is gone, and so is the need for an image to go back to the
Android app.

## Decision

- **The Mac app bundles one firmware,** `firmware_v19.bin` of `android-src`, with the shared bootloader,
  partition table and `boot_app0`. The nightly image, its manifest and `make nightly-firmware` are removed.
  The update asks for confirmation and offers no choice.
- **The app works with 19 and with the nightly build of 17,** which earlier testers have flashed, and
  recommends the update for it. It keeps refusing the released 17, told apart by the missing FreeDV bit,
  and anything older.
- **The NVS partition with the board configuration is still never written.** When firmware 19 says that it
  is missing, the app warns and points to the Android app, which can write it.
- **The simulator offers** firmware 19, the nightly build of 17, the released 17 and too old firmware.

## Consequences

- The repository no longer gets new binaries of its own; the image follows the Android app through
  upstream merges.
- Going back to an Android app that needs firmware 17 is not possible from this app.
- A radio with a missing board configuration needs the Android app.
