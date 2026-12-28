# Changelog

What changed for users of Pocket Ham, the app for the kv4p HT on iPhone, iPad and Mac, newest first. Each TestFlight build has a section of its
own, with its version, build and date.

## Unreleased

### Added

- iPhone and iPad: the app can also be installed by sideloading, for example with SideInstaller. That version has no
  iCloud sync.
- Works with firmware 19 of the kv4p HT. The status names the radio, e.g. *Connected to kv4p-vhf-1A2B3C*.
- A warning when the radio's board configuration (NVS) is missing, and crash reports of the radio in
  problem reports.
- Find repeaters: **Import from RepeaterBook** opens RepeaterBook's search in your browser for a city, a grid
  square or your location, ready for the CSV import.
- VFO A and B on the home screen, kept on each device. 🖥 ⌘1 and ⌘2 select them, ⌥⌘↑ and ⌥⌘↓ go up and down.
- RX/TX and APRS lights, and a Squelch choice beside the S-meter.
- The buttons on the radio work: each can be PTT, Open squelch or Beacon (*Settings → Transmit*). Open squelch and
  the second button need firmware 19.

### Changed

- iPhone Duo, folded: the group, **Scan** and **+** scroll with the memories, which leaves
  these more room with large text.
- **−** and **+** now also show on the Mac, and on a memory go to the previous or next memory.
- Position beacons without a chosen frequency go out on 144.800 MHz instead of the tuned channel; on UHF they stay
  off until you choose one. Choose *Current frequency* for the former behaviour.
- VHF and UHF radios each have their own beacon frequency.
- The RX/TX light replaces the speaker symbol.
- On repeater channels the app no longer acknowledges messages or digipeats by itself.
- *Report a problem*, *Source code* in About and the link to the manual lead to the repository the app was built
  from.
- **Push to talk** waits while a beacon goes out first, and the status says so.
- 🖥 **Update firmware…** writes firmware 19. There is no choice of firmware any more.
- With the nightly build of firmware 17 the app still works, and recommends the update.
- When the radio rejects the settings, the status says so instead of *applying settings…*, and tuning again retries.
  **Push to talk** ends with a message if the radio does not start transmitting within 2 s.
- The app is now called **Pocket Ham**, at the request of the kv4p HT project: it is an app for the kv4p HT, not
  one of the project. **About** names its developer, DB3AC Angelo Cuccato. The icon no longer shows the *kv4p*
  lettering.

### Fixed

- Connecting again right after the radio was lost while transmitting no longer shows it as disconnected.
- Packets and messages of the simulator no longer go to APRS-IS or out over a real radio later.
- Importing a repeater list with a broken offset no longer crashes the app.

## 0.3.0 (20261119.2005) – 2026-11-19

### Changed

- APRS: **Send** below the packets and in a chat is a blue circle, grey while there is nothing to send. The recipient
  field says *To: all* while empty, in place of the ⓘ button on iPhone and iPad.
- iPad: the radio is no longer chosen and connected at the top of the main screen, which leaves more room for the
  memories and APRS.
- Without a connection, the memories offer it in place of **Push to talk**: the status, the choice of radio and
  **Connect**, or **Cancel** while connecting. **Disconnect** is in the settings, and on the Mac and a wide iPad also at the top right.
- iPhone Duo, open: the title row goes, as the settings button stands at the side.
- **About** no longer lists the firmwares for USB updates.
- Without a connection, the packets and a chat say *Connect the radio to send.* in place of the line to write, rather
  than showing it with a dimmed **Send**.
- The **Layers** of the map, the **Filter** of the packets and the filter of the live log open in a panel, a sheet
  on iPhone, that stays open while you switch several. The packets have the callsign, **Only for me** and the types,
  with their symbols, in one panel, and a line above the list names the filter while it is on. The live log has its
  levels and categories in one panel.
- iPad and Mac: **Packets**, **Chats** and **Map** are a sliding switch with a symbol and a name each, like the
  switch between **Map** and **List**.
- The buttons of the packets and the map float over them, which leaves the list and the map the full height. The
  map switches between **Map** and **List** with a symbol each, and **Show all** has a frame with a dot as its
  symbol.
- iPhone: the frequency and the S-meter are on the memories page only, which leaves the packets, the chats and the
  map the whole height.
- iPad and Mac: the frequency, the memories and **Push to talk** stand in a column on the left, and the packets, the
  chats and the map reach to the top of the window beside it.

### Added

- ⓧ clears the callsign of the packets' filter and the search of the live log.
- **About** names who makes the Apple app: DB3AC.
- Mac: hold the space bar to transmit, or ⌥ and the space bar for the access tone. ⌘K connects and disconnects, and
  the new **Radio** menu lists the keys.
- iPhone Duo, folded: the symbols of the pages stand at the side below the status bar, which leaves the pages more
  room.
- iPhone and iPad: a launch screen in the colours of the app icon, with its radio, instead of a black screen.

### Fixed

- iPhone: VoiceOver reads the page shown only, not the pages beside it.
- Packets, iPhone and iPad: the coordinates that open Maps have room for a finger.
- Packets: a callsign typed quickly into the filter is kept whole; the list no longer falls back to its first
  letters.
- Packets, Mac: VoiceOver names the button that exports the packets and opens its menu.
- Packets: *Clear filter* in the line above the list has room for a finger, also at the top edge of a folded iPhone
  Duo.
- Memories: the log no longer warns about the group shown at each start.
- Memories: frequencies and beacons have clear symbols of their own, also when choosing the kind of a memory.
- When an iPhone Duo folds or unfolds, an iPad window changes from narrow to wide or back, or a large iPhone turns,
  PTT and the access tone stop if they were held, and an unsent APRS message, the open settings and the page shown
  stay.
- iPhone Duo, folded: the next page no longer shows beside the status bar.
- iPhone with a notch, in landscape: the pages stand in place again, rather than further to the side with each page,
  with the next one showing at the edge.
- iPhone in landscape: the frequency is no longer cut off at the top, nor the page bar at the bottom; the bar stands
  at the right edge.
- iPhone: turning the iPhone keeps the page shown, rather than showing another one, such as the settings in place of
  the chats.
- iPhone: the app starts much sooner when it was not running before, as the map is set up only when it is needed.
- iPhone and iPad: with the largest text sizes, the frequency is no longer cut off at the left, nor the squelch symbol
  at the right.
- Mac: the app no longer quits when VoiceOver or another assistive app reads the APRS packets beside the memories.
- Small grey texts are easier to read everywhere, such as hints below settings, the last message of a chat and, on
  the Mac, the state of the connection at the bottom of the window. So are the titles and notes of sections, the
  values in the settings and in **About**, the texts of empty lists and the detailed lines of the log.
- Mac: VoiceOver names the frequency field.
- Grey symbols, such as the kind of a memory, the symbol of a packet and the pages not shown, are as dark as the
  grey texts.
- Buttons, links and red, orange or green texts, such as a failure, a warning or **Disconnect**, are in darker colours,
  so that they are easier to read on a light background.
- Map: the markers of repeaters, frequencies and beacons are a darker blue, green and orange, so that their *2m* or
  *70* is easy to read.

## 0.2.0 (20261111.2136) – 2026-11-11

### Added

- A map with your position, the repeaters and frequencies of your memories, and the APRS beacons that have a position,
  each as a layer to switch on and off, by band.
- The APRS stations and objects heard on the map, each at its last position with its symbol, within a time window
  from 15 minutes to all, also from the stored packets; a tap leads to their packets or a chat.
- *Show all* on the map brings every point and your position back into view.
- Import of the DARC repeater lists. A memory is a repeater or a frequency and can have a comment and a position.
- A settings page *Pages*, which switches APRS and its pages off.
- APRS chats: the messages to and from a station in one conversation, a new chat with **+**, *Send again* for a
  message that was not delivered, and notifications that open their chat.
- APRS history: the packets stay stored across restarts, and can be filtered, searched, deleted and exported as CSV or
  raw packets.
- APRS packets show what they are: messages, positions, objects, weather, status and capabilities, with symbols, the
  name of the radio that sent them, the distance and direction to the station, and a link to Apple Maps.
- Position beacons also go out with the screen locked.
- A choice of metric or imperial units.
- Choose a radio from the ones found over Bluetooth; the app remembers it.
- The app reports a lost connection and other errors, also by notification on iPhone and iPad and with the Dock icon on
  the Mac.
- A callsign at the first start, or listen-only mode, in which the app cannot transmit.
- A repeater access tone next to PTT.
- The squelch can be set by dragging its mark on the S-meter.
- The frequency changes digit by digit, in the channel raster.
- A memory editor in the settings, which edits, adds and reorders memories and groups.
- Settings and memories sync between your devices through iCloud.
- Other apps pause or get quieter while the squelch is open and while you transmit.
- Settings for the built-in simulated radio, to try errors without hardware.
- On the Mac, a choice of two firmwares for each update: the nightly build for this app, or firmware 17 for the
  Android app.
- A log on the device and a problem report, also after a crash.
- Tooltips on the Mac and explanations on iPhone and iPad for every control whose meaning is not obvious.
- About shows the version, the build and the commit.
- *What's New* in About shows this changelog, and after an update the app shows once what is new in that build.

### Changed

- The settings are an overview with pages: a sidebar on the Mac, a list on iPhone and iPad.
- The screen is laid out like the Android app: frequency and S-meter on top, memories or APRS below, PTT always in
  reach.
- VoiceOver, Dynamic Type up to the largest text size and contrast work on every screen. The bars above and below the
  lists are opaque, and the button to connect is a darker blue on iPhone and iPad.
- The app needs iOS, iPadOS or macOS 27.
- The app's version is its own, below 1.0 until the App Store release, instead of the Android app's.

### Fixed

- After a firmware update, the main window no longer shows a connection that is gone.

## 0.1 (20261101.2216) – 2026-11-01

### Added

- Control a kv4p HT radio from iPhone, iPad and Mac: over Bluetooth, or by USB cable on the Mac.
- A built-in simulated radio, to try the app without hardware.
- Frequency, bandwidth, CTCSS tones, squelch, power and filters, with an S-meter.
- Received audio, also with the screen locked on iPhone and iPad.
- Transmitting with PTT, held or, with sticky PTT, switched on and off.
- Memories in groups, scanning, and an import of RepeaterBook CSV files.
- APRS: packets, messages, position beacons, digipeating, APRS-IS and an iGate.
- FreeDV 2400B digital voice.
- Firmware updates of the radio by USB cable on the Mac; on iPhone and iPad, a notice of outdated firmware leads to
  the web flasher.
- Layouts for iPhone, iPad and Mac, settings, and an About window with the licences.
