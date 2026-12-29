# Parity and feedback plan

Work packages for operator feedback and for the same feature set in both apps
([ADR-0082](adr/0082-feature-parity-with-android.md)). ⬜ open · ✅ done and reviewed ·
⛔ not possible, with the reason.

## Shared behaviour (both apps implement exactly this)

- **VFO A/B:** two independent VFOs, each with its own simplex frequency, stored across
  restarts. A control shows which is active and switches; switching tunes the radio.
  Tuning by hand or by step changes the active VFO only. Choosing a memory leaves both
  VFOs untouched and *Memory* becomes the active mode; choosing A or B returns to that
  VFO. Defaults: the module's default frequency.
- **Up/down:** two buttons. In VFO mode they step the frequency by one channel (12.5 kHz
  narrow, 25 kHz wide) and stop at the module limits. In memory mode they go to the
  previous or next memory of the shown group that the module can receive, and wrap around.
  Holding repeats. Disabled while transmitting, scanning or without a radio.
- **Squelch on the home screen:** 0 to 8, applies on release, the same value as in the
  settings. Disabled while transmitting or scanning.
- **RX/TX indicator:** green while the squelch is open, red while the radio reports
  `TX_ACTIVE`, grey otherwise. Text or a content description as well, never colour alone.
- **APRS indicator:** off while neither beaconing nor digipeating is on; steady when
  either is on; flashes briefly for each packet received or sent.
- **Beacon frequency:** with no choice made by the user, 144.800 MHz for a VHF module. A
  UHF module has no default: the beacon stays off until a frequency is chosen, and the app
  says so. *Current frequency* stays available but warns that beacons then go out on the
  tuned channel, which may be a repeater. An explicitly stored choice is never changed.
- **Repeater channels:** no automatic acknowledgements and no digipeating while transmit and
  receive frequencies differ ([ADR-0088](adr/0088-no-automatic-aprs-on-repeaters.md)).
- **Problem reports** and the other links to the project lead to the repository the app was built from
  ([ADR-0089](adr/0089-links-follow-the-building-repository.md)).
- **Repeater access tone:** as in [ADR-0045](adr/0045-repeater-access-tone.md).

## Wave 1: foundation and feedback

| | # | Package | App |
|---|---|---|---|
| ✅ | W1 | Build workflows: Android APK; iOS IPA without iCloud and its sideloading source JSON | both |
| ✅ | W2 | Protocol and firmware v19: HELLO with device name, new flags, crash report, bundled firmware | Apple |
| ✅ | W3 | Shared behaviour above | Android |
| ✅ | W4 | Shared behaviour above, as far as missing | Apple |

## Wave 2: Android catches up

| | # | Package |
|---|---|---|
| ✅ | A1 | Listen-only mode and callsign question |
| ✅ | A2 | Memories: kind, comment, position, own access tone, sorting, DARC and RepeaterBook CSV import |
| ✅ | A3 | APRS: packet filter, search, export, history limits, distance, units |
| ✅ | A4 | APRS chats with unread count and notifications |
| ✅ | A5 | Map with memories and APRS stations |
| ✅ | A6 | Simulator as a choice of radio |
| ✅ | A7 | Log and problem report, *What's new*, pages that can be switched off |

## Wave 3: Apple catches up

| | # | Package |
|---|---|---|
| ✅ | I1 | Physical button actions, squelch override, separate VHF and UHF beacon frequencies |
| ✅ | I2 | RepeaterBook search; on Apple in the browser, as its API terms exclude this app ([ADR-0091](adr/0091-repeaterbook-search-in-the-browser.md)) |

## Not possible or deferred

- ⛔ **Wide FM broadcast reception:** the SA818 module receives narrow FM in the 2 m or
  70 cm range only.
- ⛔ **iCloud sync on Android** and in the sideloaded iOS app: needs an Apple developer team.
- **FT8** and **Raspberry Pi:** deferred by the maintainer.
- **SSTV** ([ADR-0063](adr/0063-sstv.md)) and **talking without a radio**
  ([ADR-0077](adr/0077-talking-without-a-radio.md)) exist in neither app yet.
