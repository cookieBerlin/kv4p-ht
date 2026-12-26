# ADR-0086: Firmware 19 only, the same as the Android app's

- **Status:** Proposed
- **Date:** 2026-12-26
- **Supersedes:** [ADR-0049](0049-two-bundled-firmwares.md)

## Context

[ADR-0049](0049-two-bundled-firmwares.md) bundled two firmwares, as the released firmware 17 sent its voice as
Opus and had no Bluetooth LE: a nightly build for this app and firmware 17 for going back to Android. Both reported
version 17, so the app told them apart by the FreeDV feature bit.

Upstream released v2.1.0.0 and v2.1.0.1 in December 2026, and later raised the firmware to version 19. The Android
app now ships firmware 19 (`firmware_v19.bin`, `FirmwareUtils.PACKAGED_FIRMWARE_VER = 19`), which has ADPCM voice,
USB, Bluetooth LE and FreeDV, and requires exactly that version: any other, older or later, counts as outdated and
the app offers to flash it. The project's web flasher offers firmware 19 as well. Firmware 19 also ends the `HELLO`
with the device name, which Android requires (protocol spec §4.3).

## Decision

- **The Mac app bundles one firmware,** the Android app's: bootloader, partition table, `boot_app0` and
  `firmware_v19.bin` from `android-src`, as before for the regions. It suits both apps, so a radio moves between
  them without flashing.
- **The nightly image goes,** with its manifest in `apple-src/App/Firmware/`, `make nightly-firmware` and its
  script. There is nothing to choose: *Flash radio…* shows the firmware and the SHA-256 of its app image and asks
  for a confirmation.
- **The app requires exactly firmware 19,** as Android does (`RadioFailure.firmwareMismatch`). The rule by the
  FreeDV bit goes, with the failure for the Android firmware. A `HELLO` without the name still counts as outdated
  firmware.
- **iPhone and iPad point to a Mac with this app and to the web flasher,** which runs in Chrome or Edge on a
  computer, with a link to it and to the manual.
- **The simulator offers the current and a too old firmware;** the Android firmware goes. Settings saved with it
  fall back to the defaults.
- **The NVS partition is still never written.** Writing the board configuration with the firmware is planned in
  milestone 11.2, with an ADR of its own.

## Consequences

- No firmware binary of our own in the repository any more; the bundled firmware follows the Android app with each
  back-merge, and `KV4P.packagedFirmwareVersion` follows `PACKAGED_FIRMWARE_VER`, pinned by the flasher vectors.
- Every upstream firmware bump requires a new app build, as in Android. A radio flashed by a newer Android app is
  refused until this app catches up.
- Radios with the nightly builds between 17 and 19 must be flashed once.
