# Hardware tests

The tests that only real hardware can confirm. Every test has an ID. A test stays
open until the maintainer marks it as done for that platform.

**Status:** ⬜ open · ✅ done · – does not apply. iOS means iPhone and iPad.

| ID | Test | Mac | iOS |
|---|---|---|---|
| [HW-01](#hw-01) | BLE connection, firmware and module type | ✅ | ✅ |
| [HW-02](#hw-02) | USB connection | ✅ | – |
| [HW-03](#hw-03) | RX audio for 10 minutes | ⬜ | ⬜ |
| [HW-04](#hw-04) | PTT into a dummy load | ⬜ | ⬜ |
| [HW-05](#hw-05) | Reconnect after a power cycle | ⬜ | ⬜ |
| [HW-06](#hw-06) | Out-of-range frequency | ⬜ | ⬜ |
| [HW-07](#hw-07) | Tuning confirmed by the radio | ⬜ | ⬜ |
| [HW-08](#hw-08) | APRS reception | ⬜ | ⬜ |
| [HW-09](#hw-09) | APRS message and acknowledgement | ⬜ | ⬜ |
| [HW-10](#hw-10) | APRS-IS feed and iGate | ⬜ | ⬜ |
| [HW-11](#hw-11) | Position beacon and digipeating | ⬜ | ⬜ |
| [HW-12](#hw-12) | Memory with offset and tone, scan | ⬜ | ⬜ |
| [HW-13](#hw-13) | Firmware update over USB | ⬜ | – |
| [HW-14](#hw-14) | FreeDV 2400B | ⬜ | ⬜ |
| [HW-15](#hw-15) | Audio session | – | ⬜ |
| [HW-16](#hw-16) | Background operation | – | ⬜ |
| [HW-17](#hw-17) | Settings survive a restart | ⬜ | ⬜ |
| [HW-18](#hw-18) | Outdated firmware notice | – | ⬜ |
| [HW-19](#hw-19) | Layouts on real devices | ⬜ | ⬜ |
| [HW-20](#hw-20) | Permissions on first use | ✅ | ✅ |
| [HW-21](#hw-21) | Choosing a radio over Bluetooth | ✅ | ✅ |
| [HW-22](#hw-22) | Reporting a failed connection | ⬜ | ⬜ |
| [HW-23](#hw-23) | PTT starts quickly | ⬜ | ✅ |
| [HW-24](#hw-24) | Memory editor | ⬜ | ⬜ |
| [HW-25](#hw-25) | Other audio on a real radio | – | ⬜ |
| [HW-26](#hw-26) | Mute other apps on a Mac | ⬜ | – |
| [HW-27](#hw-27) | Repeater access tone | ⬜ | ⬜ |
| [HW-28](#hw-28) | Deviation of the access tone | ⬜ | ⬜ |
| [HW-29](#hw-29) | Callsign and listen-only | ⬜ | ⬜ |
| [HW-30](#hw-30) | Settings sync between two devices | ⬜ | ⬜ |
| [HW-31](#hw-31) | Memory sync between two devices | ⬜ | ⬜ |
| [HW-32](#hw-32) | Distance to APRS stations | ⬜ | ⬜ |
| [HW-33](#hw-33) | APRS symbols and radios | ⬜ | ⬜ |
| [HW-34](#hw-34) | APRS packet types and units | ⬜ | ⬜ |
| [HW-35](#hw-35) | Beacons with the screen locked (iPhone) | – | ⬜ |
| [HW-36](#hw-36) | APRS history | ✅ | ✅ |
| [HW-37](#hw-37) | APRS messages and notifications | ⬜ | ⬜ |
| [HW-38](#hw-38) | Audio after the move to version 27 | ⬜ | ⬜ |
| [HW-39](#hw-39) | Log and problem report | ⬜ | ⬜ |
| [HW-40](#hw-40) | APRS chats | ⬜ | ⬜ |
| [HW-41](#hw-41) | Frequency steps | ⬜ | ⬜ |
| [HW-42](#hw-42) | Memory kinds and DARC import | ⬜ | ⬜ |
| [HW-43](#hw-43) | Map | ⬜ | ⬜ |
| [HW-44](#hw-44) | Layout change while in use | – | ⬜ |
| [HW-45](#hw-45) | Connecting where PTT stands, and the Mac's keys | ⬜ | ⬜ |
| [HW-46](#hw-46) | SSTV reception | ⬜ | ⬜ |
| [HW-47](#hw-47) | SSTV by sound, without a radio | ⬜ | ⬜ |
| [HW-48](#hw-48) | SSTV templates and their sync | ⬜ | ⬜ |
| [HW-49](#hw-49) | SSTV series | ⬜ | ⬜ |
| [HW-50](#hw-50) | Firmware 19 and its device name | ⬜ | ⬜ |

## TestFlight

`make testflight` writes the open tests of each platform, with their IDs and titles,
to `.build/testflight/WhatToTest-<platform>.txt`. Paste that text into *What to Test*
of the build in App Store Connect. A test leaves the list once it is marked as done
here. The steps stay in this document.

## Test steps

Transmit only into a dummy load, and only with a valid amateur radio licence.

### HW-01

Connect over BLE. The firmware version and the module type are shown correctly.
Without the app: `cd apple-src && swift run kv4p-probe --ble`.

### HW-02

Connect over USB. Without the app: `swift run kv4p-probe --serial`; add `--reset`
if the radio was already running, so that it restarts and sends `HELLO`.

### HW-03

RX audio plays for 10 minutes without drop-outs, over BLE and on the Mac also over
USB. Use a signal on the frequency, or `swift run kv4p-sim-peripheral --signal` on
a second Mac. `swift run kv4p-probe --ble --listen 600` reports the block rate, the
largest gap and the underruns the jitter buffer would have.

### HW-04

PTT into a dummy load, over BLE and on the Mac also over USB. *On air* is shown and
a second receiver hears the voice clearly. TX stops when PTT is released and when
the link drops: switch off Bluetooth or pull the cable while transmitting.

### HW-05

Switch the radio off and on. The app connects again.

### HW-06

An out-of-range frequency is rejected.

### HW-07

Tuning is applied and confirmed by the radio. Without the app:
`swift run kv4p-probe --serial --reset --tune 145.525`, then back.

### HW-08

Tune to the regional APRS frequency. Packets appear in the APRS list and match what
the Android app shows for the same packets.
`swift run kv4p-probe --ble --tune 144.8 --listen 600` prints them.

### HW-09

Send an APRS message to a second station or the Android app, into a dummy load
nearby. It arrives, and the acknowledgement turns the message *delivered*. A
message to your own callsign is acknowledged.

### HW-10

With *Show nearby APRS-IS packets* on, internet packets appear. With the iGate on,
a received RF packet shows up on aprs.fi as gated by your callsign.

### HW-11

Send a position beacon into a dummy load. A second receiver decodes the position
and the symbol. With digipeating on, a WIDE1-1 packet is repeated once.

### HW-12

Tune a memory with offset and tone. A second radio hears the TX on the offset
frequency with the tone. The scan stops on a busy memory.

### HW-13

Connect a radio with an older firmware by USB: the app says that it needs firmware 19. Choose
*Flash radio…*: the window shows firmware 19 with its SHA-256. It flashes and verifies, and the
app reconnects; the radio answers over USB and Bluetooth LE, with sound in both directions into
a dummy load. The Android app 2.1 works with the same radio. A radio with a board configuration
keeps it.

### HW-14

Use FreeDV 2400B with a second FreeDV station, such as another kv4p HT with the
Android app, into a dummy load. Voice is understood in both directions. Analog
signals keep the squelch closed in FreeDV mode.

### HW-15

RX plays on the speaker and on a Bluetooth headset. A phone call during reception
pauses the audio, and it resumes afterwards. A call or an unplugged headset during
a transmission ends it.

### HW-16

With the screen locked for 10 minutes, RX audio plays without drop-outs over BLE
and APRS packets keep arriving. Switching off the radio while the screen is locked
shows the lost connection when the app is opened.

### HW-17

Change sticky PTT, mic gain, the TX limits, the APRS settings and the memory group.
After a restart of the app, they are unchanged.

### HW-18

Try to connect to a radio with firmware 17, which has no Bluetooth LE. The bottom of the screen
shows the notice, which points to a Mac and the web flasher, with links to the web flasher and
the manual. The web flasher opens.

### HW-19

On an iPhone and an iPad, in portrait and landscape, the header, the memories, APRS
and the settings are usable and PTT is easy to reach. On an iPad, memories and APRS
stand side by side, and a narrow window shows pages instead. On an iPhone, swiping and
the bar at the bottom change between the memories, APRS and the settings. On a Mac,
they stand side by side, and ⌘, opens the settings. All explanations are readable: tooltips on the
Mac, texts and ⓘ on iPhone and iPad.

### HW-20

On a fresh install from TestFlight, the app asks for nothing at its start. The first
**Connect** over Bluetooth asks for Bluetooth, the microphone and the location, and on
iPhone and iPad for notifications. After that, the radios appear under **Radio**.
Without the microphone, a text with **Open Settings** replaces PTT. Without the location,
the beacon switch is grey with a text below it. Without Bluetooth, **Connect** is grey
for Bluetooth radios with a text, and USB and the simulator still work.

### HW-21

With two radios on, or one radio and `swift run kv4p-sim-peripheral` on a second Mac,
both appear under **Radio**. The app connects to the one you choose. After a restart
of the app, that radio is still chosen and the app connects to it. A radio you
switched off stays in the list, and connecting to it does not reach another radio.

### HW-22

Connect over Bluetooth, then switch the radio off. On the Mac, a dialog opens once,
and the status bar shows the reason; with another app in front, the Dock icon also
bounces. On iPhone and iPad, with the app in front, the reason shows once in red above PTT.
Allow notifications at the first connection, then lock the screen and switch the radio
off: one notification arrives, and the reason shows on return. Choosing **Disconnect** reports nothing.

### HW-23

Connect the radio and press PTT. The press gives a light vibration at once (iPhone).
The button turns red without a noticeable delay, and the microphone indicator of iOS
lights only while PTT is on, not while merely connected. Moving the finger on the
button does not end the transmission.

### HW-24

Memories from an earlier version are still there after the update. In **Manage
memories…**, drag groups and memories by their handles: the order stays after a restart,
and the main list and the scan follow it. A tap opens a group or a memory. Every field of
the memory form shows its label. Move and delete several memories, rename and delete a
group. Import a RepeaterBook CSV twice into the same group: the second time, the
assistant says that the repeaters are already there.

### HW-25

Play music, then a podcast, on an iPhone connected to the radio over Bluetooth, unlocked
and locked. A second radio transmits a counted sentence: every word arrives, the podcast
pauses, the music gets quieter, and both return after the set time. Press PTT while they
play: a third radio hears no music. Unlock after a locked reception: PTT works at once. With
*Keep playing*, nothing changes. With a Bluetooth headset, repeat all of this and note
how long the first words take.

### HW-26

On a Mac, choose *Mute other apps*: the system asks nothing, and no recording dot shows.
Play music and a video in a browser. With a signal from a radio, both go silent while the
radio stays audible, and return after the set time. Press PTT while they play: a second
radio hears nothing of them. Change to headphones while they are muted: they stay silent.
Force quit the app while they are muted: they become audible.

### HW-27

Choose a tone in the settings. Hold **Tone** next to PTT, listening with a second radio:
first silence, then the tone for the set time, then the transmitter stops, also if the
button is still held. The microphone indicator stays off, and the tone plays on the device.
On an iPhone it vibrates all the time while held. Release early: the transmitter stops at
once and a message says so. A real repeater opens. Music in another app keeps playing.

### HW-28

With a deviation meter or a service monitor, measure each tone with and without
pre-emphasis at the 50 % level. Note whether the level should change, and whether the first
or last moments of the tone get lost at the transmitter.

### HW-29

Start with no callsign: the app asks, and the question closes only with a choice. Choose
*Listen only* with a radio connected: there is no PTT, no tone button and no message line, a
second radio hears nothing from a beacon, a digipeat or an acknowledgement, and reception
works. Enter a callsign: the iGate can be used. Turn *Listen only* off while PTT is not
pressed: PTT returns. Hold sticky PTT and remove the callsign in the settings: the
transmission ends at once.

### HW-30

With two devices on the same Apple ID, both signed with a team. Enter a callsign on one: after
a while it appears on the other, and the question at the start closes there. Change sticky PTT
and the beacon frequency: they follow. Remove the callsign: it goes on the other device as
well, without the question. Change the mic gain or listen only: the other device stays as it
is. Turn *iCloud sync* off on one: changes no longer pass in either direction; on again, it
catches up. Install on a new device with no settings: it changes nothing on the others.

### HW-31

With two devices on the same Apple ID, both signed with a team, and the CloudKit schema in the
development environment. Add a memory on one: after a while it appears on the other without a
restart. Rename, move to another group, sort and delete: the other device follows. With memories
that already exist on both devices, the first sync leaves one of each. Tune to a memory while
others change. Turn off the network, change on both, turn it on again: nothing is lost, and the
later change of a field counts. Turn *iCloud sync* off and restart: changes stay on the device.
A TestFlight build additionally needs the schema deployed to production.

### HW-32

With a real position and packets of stations whose place you know: distance and direction fit,
in the unit of the system. The coordinates open Apple Maps with a pin named after the station.
Before location access is decided, *Show distances* asks for it; denied, the list shows only the
coordinates, without a hint. The location indicator stays off while the APRS list is not on screen.

### HW-33

With packets of real stations on the APRS frequency, or APRS-IS: symbols show as icons with their
meaning. A Yaesu or Kenwood Mic-E radio shows its name, and no longer marks such as `_3` in the
comment. The tooltip on the Mac and holding the icon on iPhone and iPad show the details, and holding
the text of a row still selects it. A digipeater with an overlay shows its letter. The icons are
readable in light and dark mode, and the beacon symbols in the settings show theirs.

### HW-34

On the APRS frequency or with APRS-IS: a weather station shows only what it reports, and the units
follow *Units* under *APRS* in the settings, and so does the distance. A repeater object reads as
frequency, offset and range, a removed object is crossed out, and packets only from the internet and
digipeated ones are marked. Status, capabilities, telemetry and bulletins say what they are. Holding
or pointing at any icon shows its details. On a second device, *Units* follows.

### HW-35

On an iPhone with a radio, a callsign and access while using the app; only with a licence, as this
transmits. Turn the beacon on with a short interval, then lock the screen. A second radio or APRS-IS
shows the beacons at that interval, also after an hour, and the system's location indicator shows. After
ending the beacon, the indicator goes. With *Beacon in the background* off, no beacon goes out with
the screen locked, there is no indicator, and the beacon goes out when the app returns. Take away
location access or go without a position: one notice comes, not one per beacon. Note the battery used.

### HW-36

Receive packets on the APRS frequency and end the app: after a new start the list is back. Send a
message and end the app before an acknowledgement comes: after a new start it shows as not delivered,
and is not sent again. With the APRS-IS feed on, its packets stay in the list but are gone after a
restart, unless *Keep internet packets* is on; a message to you stays either way. Delete one packet
with the button on its row, and all of them in the settings. Turn *Keep packets* off and answer the
question both ways. With a long list, **Load more** brings older packets, and the app stays smooth.
Search by callsign, *For me* with a message to another SSID of yours, and *Types* find older stored packets too.
Export both formats and open the CSV in a spreadsheet: a text such as `=1+1` stays text. *Settings*, *APRS*, *Packets*
shows the list over the full height, and its filter leaves the main page alone. After a restart both filters are back.
The box on a row is filled for a stored packet and empty for one only from the internet with *Keep internet packets* off,
and *Stored packets* in the settings counts the filled ones. After an update from the version before this, the old packets are gone and the count starts again at 0.

### HW-37

A tap on a received message fills in its sender and moves to the text; on an own message it fills in the
recipient. On the packets page a tap does nothing, and *Reply* in the row's menu goes back to the main page.
With the app in the background, also on a Mac behind another app, a message to your callsign with another SSID
brings one notification with its sender and text, despite repeats. A bulletin or a message to others brings none,
and neither does anything with *Notify about messages to me* off. On an iPhone, new messages show as a number on
the APRS page, which ends when you open it. Refuse notifications in the system settings: the switch offers a way there.

### HW-38

The audio adapters use the calls of version 27. Listen to a real radio, and transmit into a dummy load: sound
comes out in both directions. Change the output device while listening, and start transmitting again afterwards.
On iOS, a phone call or Siri while listening stops the audio, and it comes back afterwards, or the app says that it
cannot. With *Pause podcasts, lower music*, a podcast that returns after a transmission brings no such message.

### HW-39

*Settings*, *Logging*, *Live log*: connect the radio and new lines appear as they happen. Scrolling up stops following, and
*New lines* goes back. Pause, filter and copy work, and a remembered filter says that it is on. *Report a problem*: *Show the report* lists your connection with its firmware and frequencies, and neither your
callsign, message texts, positions, the port's name nor other apps' names. Switch the radio off while connected over
Bluetooth: the report gives a reason. Stop iCloud with a failed sync, if you can: the report gives its code. Share the file, and open the prepared issue without sending it. *Detailed logging* adds
packets by their kind. Delete the log: the report starts anew. On a TestFlight build, after a crash, the app asks once
at a later start whether to report it; when the system delivers this is up to the system, so it can take a while.

### HW-40

Receive messages from two stations, one with an SSID, and send one: *Chats* lists both, newest first, with the
number of unread messages, and a tap opens one with your message on the right and its delivery. The number on the
APRS page goes down when you open the chat, and stays down after a restart. A tap on such a message under *Packets*
opens its chat. With more than 500 packets, older messages still show in their chat. *Keep messages for* set to 30
days lets an older message go, while with *No limit* it stays as other packets go. Change your callsign: the chats
change with it. Write in a chat: the counter stops at 61, and the message arrives whole on another radio. Start a
chat with *New chat*. Let a message go unanswered until it fails, and *Send again* replaces it in the chat while the
packets keep both. Delete a message and a whole chat. In listen-only mode, a chat has no input.
With the app in the background, a tap on the notification of a message opens its chat, also from the settings. With
the simulator, try each *Answer to messages*: delivered, a reply after *Reply after*, rejected, and no answer.

### HW-41

Receive only; do not transmit. Connect the real radio and step the frequency.
- 🖥 Mac: scroll over each digit, with a mouse and with a trackpad, and press ↑ and ↓ in the field. Repeat with ⌥.
- 📱 iPhone and iPad: swipe on each digit, hold **−** and **+**, and swipe after a hold.

Check:
- Narrow steps by 12.5 kHz and wide by 25 kHz.
- A step carries over and stops at the limits of the radio.
- After fast steps, the shown frequency stays where you stopped. A known signal on that frequency is heard, so the
  radio has the same frequency.
- While the frequency steps, the window does not scroll.
- On a device in a language with a decimal comma, the frequencies show a comma, and a frequency typed with a comma or
  a point tunes.

### HW-42

Receive only; do not transmit. On a device with memories of an earlier version, start the new version: memories
with an offset are repeaters, the others frequencies. With two devices on the same Apple ID and *iCloud sync* on,
change the kind, comment and position of a memory on one: the other follows, and its memories migrate the same way.
A TestFlight build needs the schema deployed to production first.

Download a CSV export from the DARC repeater lists and import it with **Import from DARC** without a radio
connected, once into a new group and once without a group. The preview counts repeaters, beacons and what it leaves
out. Both bands are imported, with the position (latitude and longitude) and, if chosen, 1750 Hz for 3 s. Connect a
2 m radio: the 70 cm memories are hidden and the list says so; with a 70 cm radio, the other way round. The
imported repeaters tune with the right offset and tone, and a known repeater is heard. Clear the comment of one
memory and import the same file again: only that memory is completed, nothing is added.

### HW-43

Receive only; do not transmit. With memories that have a position, such as repeaters imported from the DARC lists,
open **Map**. If the app has not asked for the location yet, the map does not ask by itself; the arrow at the top
asks. With access granted, the blue dot shows your real position, and the map shows it and the memories. Move the map: it
stays there while you walk, and the arrow button of the map centres it; **Show all** brings every point and your
position back into view. The layers switch repeaters, frequencies
and beacons. With 2 m and 70 cm memories, *Radio's band* shows only the band of the connected radio, both while
none is connected; *2 m*, *70 cm* and *All* show what they say, and the markers read *2m* or *70*. Tap a repeater nearby and **Tune**: the radio tunes to it and a known repeater is heard; one for the
other band has no **Tune**. **List** shows the nearest first, with plausible distances and directions. Without the
internet, the parts seen before still show. With the APRS-IS feed on, or packets heard on the air, the stations of the
last hour show with their symbols, each at its last position; *15 min* and *All* change that, also with the app
restarted. Tap one: **Packets** shows its packets, **Chat** its chat. Switch APRS off: the stations go. Switch the map
off in **Settings → Pages**: the page goes.

### HW-44

Into a dummy load. Use a device whose layout changes while the app runs: an iPhone Duo folded or opened, an iPad
window resized from narrow to wide, or a large iPhone turned. Hold PTT and change the layout: the radio stops
transmitting. With sticky PTT on, press PTT once and change the layout: it keeps transmitting until PTT is pressed
again. Hold the access tone and change the layout: the tone ends. Write a message in the packets and in a chat without
sending it, and change the layout: both texts are still there. Open a page of the settings and change the layout:
it stays open, also when changed back. Show the map, change to the wide layout: the map is beside the memories.

### HW-45

Into a dummy load. With the radio off, open the memories: in place of **Push to talk**, the status, **Radio** and
**Connect** show. Choose the radio and connect: while it connects, **Cancel** ends the attempt. Once connected, PTT
stands there alone. Disconnect in ⚙ **Settings**: the connection comes back in place of PTT. On a Mac and a wide
iPad, also disconnect with the small **Disconnect** at the top right; on a Mac also with ⌘K, and connect with ⌘K. On a Mac, hold the space
bar: the radio transmits until you let go; with ⌥, the access tone goes out. Hold the space bar and switch to
another app with ⌘Tab: the transmission ends. Click into the frequency field and press the space bar: nothing is
sent.

### HW-46

Needs an SSTV signal on the air: a second station that sends SSTV, for example another radio with an SSTV app, or
the ISS during an SSTV event on 145.800 MHz. Tune to it with the radio connected and open **SSTV**: with the VIS code,
the image builds up line by line and names its mode; once complete, it is in the gallery with mode, time and
frequency. Receive one more with another page shown and, on iPhone, with the screen locked: it arrives as well, with a
notification. Open an image, share it and save it to Photos; delete it. Switch SSTV off in **Settings → Pages**: the
page goes, and a new image is not received.

### HW-47

Needs two devices with the app, such as a Mac and an iPhone, and no radio connected. Open **SSTV** on both. On one,
**Listen with Microphone**; on the other, **Send an Image…** and **Play**, in Robot 36 and then in Martin 1 or PD 120,
side by side and from a few metres. The image builds up, is recognisable and is in the gallery without a frequency.
Do it again the other way round. Also:

- Listen on iPhone with the screen locked: the image arrives, with a notification.
- Connect or remove a headset while listening: it goes on. Remove headphones while playing: the image stops and does
  not go on aloud.
- Take a call while listening: it ends, and the page says so.
- Connect a radio while listening and while playing: both end, and PTT works as usual.

### HW-48

Needs a Mac and an iPhone or iPad on the same Apple ID with *iCloud sync* on. On the Mac, make a template with a photo,
a text and the locator, and save it: it arrives on the iPhone with its image, and the memories are still all there. Drag
its text on the iPhone, pinch the photo, save: the Mac shows the change. Open it without a network, change the text and
**Send** into a dummy load: the template stays as it was. Move and delete templates: the other device follows. Update
from the last version with memories stored: all of them are still there. Open a template on the Mac, right-click its
image and choose **Export Photo…**: the saved file opens as the photo, without the texts. On the iPhone, open it, hold
the image, **Share Photo…** and **Save Image**: it is in Photos, after the question for adding photos. Hold a template
on the page: **Edit** opens it.

### HW-49

Into a dummy load, with a second radio to transmit on the frequency. Send a series of two templates in Robot 36 with a
pause of 30 s and 2 rounds: four images go out with their pauses. On iPhone, lock the screen meanwhile: it goes on.
Transmit with the second radio at the end of a pause: the page says it waits, and the next image goes out a few seconds
after the frequency is free. Press PTT in a pause: you can speak, and the series waits for you. **Stop Series**
in the pause and during an image: it ends at once. Switch the radio off during a pause: the series ends and says why.

### HW-50

A radio with firmware 19 connects over USB and Bluetooth LE, with sound in both directions into
a dummy load. `swift run kv4p-probe` prints its name, such as `kv4p-vhf-` and six hex digits,
the same as its Bluetooth name.
