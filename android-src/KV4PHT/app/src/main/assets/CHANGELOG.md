# Changelog

## Unreleased

### Added

- A *Map* page with your memories and the APRS stations heard, or both as a list by distance. Before
  the first map from OpenStreetMap is loaded, the app says what its server learns and asks. It can be
  switched off under *Settings*, *Pages*.
- A simulated radio to try the app without hardware: choose *Simulator* under *Connect radio*. It receives
  signals and APRS packets, answers your chat messages, and nothing is transmitted or sent to the internet.
  What it sends and receives is marked *Simulator* and cannot be sent again over a real radio.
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
- APRS chats, one per station, with unread counts, *Send again* and a notification for messages to
  you (*Notify about messages to me* in the settings).
- APRS: filter the list by callsign, for me or by type, and export it as CSV or raw packets.
- APRS: distance and direction to a station, and metric or imperial units.
- APRS: choose how long packets and messages are kept, delete single ones or all, and *Load more*
  for older ones.

### Changed

- The download is larger, about 16 MB more, for the map.
- The permission for notifications is asked once when a radio connects, or when you first open the
  chats or switch notifications on, no longer at the start.
- APRS: the *Message filter* setting is now *Only for me* in the filter of the list.
- APRS: on a new installation, packets are kept for 30 days unless you choose otherwise; if you
  already have packets, they stay without limit. New packets only from the internet are not kept
  unless you choose so; messages for you stay.
- The memory list shows kind and comment and asks before it deletes. It lists only what the
  connected radio receives and says how many memories are hidden.
- The list, the scan and up and down follow your order of memories.
- Repeaters added by the online search keep their comment and position.
- Without a callsign, nothing is transmitted.
- APRS: on repeater channels, automatic acknowledgements and digipeating pause.
- *Report a problem* opens its GitHub issue in the repository the app was built from.
- Without a beacon frequency of your choice, position beacons on 2 m go out on 144.800 MHz, not on
  the frequency you are tuned to.

### Fixed

- After going back to an older version, the app no longer crashes on data written by a newer one: it says so, leaves the data as it is and asks to update.
- When the radio rejects the settings, the app says so, and tuning again retries.
- When the radio does not start transmitting, PTT ends with a message. While an APRS packet waits
  for a clear channel, the app says that instead.
