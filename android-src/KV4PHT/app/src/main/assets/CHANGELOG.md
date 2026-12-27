# Changelog

## Unreleased

### Added

- Two VFOs, A and B: switch between them, each keeps its own frequency.
- Up and down buttons that step through memories or frequencies.
- Squelch on the home screen.
- RX/TX and APRS lights on the home screen, each with its state in words.
- A repeater access tone, such as 1750 Hz.
- Listen only: the app does not transmit. A start without a callsign asks for one or offers this.
- APRS can be switched off under *Settings*, *Pages*.
- *Logging* in the settings: a log on this device with a live view and detailed logging, and
  *Report a problem*, which shows the report before you share it or opens a GitHub issue.
- *What's new*, this list, also offered once after an update to a new version.
- Memories have a kind (frequency, repeater or beacon), a comment, a position and their own access
  tone.
- *Manage memories* in the settings: drag groups and memories into your order, move or delete several,
  rename or delete a group.
- Import repeaters from a RepeaterBook CSV export or a DARC repeater list.

### Changed

- The memory list shows kind and comment and asks before it deletes. It lists only what the
  connected radio receives and says how many memories are hidden.
- The list, the scan and up and down follow your order of memories.
- Repeaters added by the online search keep their comment and position.
- Without a callsign, nothing is transmitted.
- Without a beacon frequency of your choice, position beacons on 2 m go out on 144.800 MHz, not on
  the frequency you are tuned to.

### Fixed

- When the radio rejects the settings, the app says so, and tuning again retries.
- When the radio does not start transmitting, PTT ends with a message. While an APRS packet waits
  for a clear channel, the app says that instead.
