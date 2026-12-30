# Pocket Ham — User Manual

> **Status:** the Apple app is in development and not released yet. This manual
> grows with each feature; sections marked *planned* describe intended behaviour.
> Platform notes: 🖥 macOS · 📱 iOS/iPadOS.

## Contents

1. [Requirements](#requirements)
2. [Installation](#installation)
3. [The main window](#the-main-window)
4. [Connecting the radio](#connecting-the-radio)
5. [Receiving](#receiving)
6. [Transmitting](#transmitting)
7. [Memories and scanning](#memories-and-scanning)
8. [APRS](#aprs)
9. [Map](#map)
10. [SSTV](#sstv)
11. [FreeDV digital voice](#freedv-digital-voice)
12. [Settings](#settings)
13. [Firmware updates](#firmware-updates)
14. [Troubleshooting](#troubleshooting)

## Requirements

- 🖥 Mac with Apple Silicon, macOS 27 or later.
- 📱 iPhone or iPad with iOS/iPadOS 27 or later.
- A kv4p HT radio with the firmware for this app, the nightly build. The released firmware 17
  is for the Android app, and this app does not connect to it
  (see [FAQ](faq.md#which-firmware-do-i-need)). 🖥 The Mac app can write it over USB.
- A valid amateur radio license to transmit.

## Installation

📱🖥 **TestFlight:** test builds for iPhone, iPad and Mac come through Apple's
TestFlight app. Install TestFlight from the App Store and open the
[public invitation](https://testflight.apple.com/join/YyNEfBpK) on your device. A build expires after 90 days;
TestFlight then offers the current one.

🖥 To build from source, open `apple-src/App/KV4PHT.xcodeproj` in Xcode and run
the `KV4PHT` scheme (signed to run locally, no developer account needed), or see
[`apple-src/CLAUDE.md`](../../apple-src/CLAUDE.md).

## The main window

<img src="site/img/screens/iphone-memories-light.webp" width="250" alt="The main screen of an iPhone: the frequency, the S-meter, the memories and Push to talk">

The structure is the same on all devices, and similar to the Android app:

- **On top:** the name of the active memory, the frequency, the squelch state and the S-meter; 🖥 and on a wide
  📱 iPad, while connected, a small **Disconnect** at the top right. Type a frequency and press Return to
  tune, or step it digit by digit (see *Receiving*).
- **Below:** the memories, APRS and the map. 🖥 and on a wide 📱 iPad the header, the memories and **Push to talk**
  form a column on the left, and beside it a switch between **Packets**, **Chats** and **Map**, each with its symbol
  and name, or its symbol alone with large text, reaches from the top to the bottom of the window. With APRS switched off (⚙ **Settings → Pages**), the map has that side to itself; with both
  switched off, the memories take the whole width.
- **At the bottom:** a large **Push to talk** button and any messages. The button shows only while the radio is
  connected, 📱 on an iPhone as a microphone. Otherwise the connection stands in its place: the status or why the
  last connection failed, the choice of **Radio** and **Connect**, or **Cancel** while connecting. 📱 The other pages
  of an iPhone show the status only. 🖥 While connected, the status stands in a bar at the bottom of the window.
- A message, red for a problem such as a missing location and green for a finished
  import, shows at the
  bottom of the screen until you dismiss it with ✕: 📱 on an iPhone above the bar with
  the pages, otherwise above **Push to talk** and in the 🖥 settings window.
- ⚙ **Settings:** all other settings. 🖥 It opens the settings window (⌘,).

📱 On an iPhone or in a narrow iPad window, **Memories** (☰), **Packets**, **Chats** (two speech bubbles), **Map**
and ⚙ **Settings** are pages: use the symbols in the bar at the bottom, or swipe sideways. With the iPhone turned sideways, the bar
stands at the right edge, so that the memories, the header and **Push to talk** fit in the lower height. The pages form a ring: a swipe
to the right on the memories goes straight to the settings, and a swipe to the left there back to the memories. The
symbols keep their size with larger text; hold one to see it large with its name. The app opens the page you used
last. Without APRS, *Packets* and *Chats* go from the bar and the ring, and without the map, *Map*. On the map, a
swipe moves the map; the bar changes the page. **Push to talk** and the header are on the memories page only; the other pages reach to the top. On a page within the
settings, a swipe to the right goes back to their list. With the largest text sizes, the header grows less than the
rest, and the line of the frequency keeps its size, so that it fits with − and + beside it. Rows that no longer fit
side by side, such as the line to write a message, stand one below the other. On a folded iPhone Duo, the symbols of the
pages stand at the side below the status bar instead of at the bottom.

📱 The layout can change while you use the app: when an iPad window gets wider or narrower, a large iPhone turns, or an
iPhone Duo is folded or opened. What you were doing stays: open settings stay open, an unsent message stays, and
the packets, chats or map you were looking at stay in view. A held **Push to talk** or access tone stops, so the radio
does not keep transmitting; sticky PTT stays on.

Controls that are not self-explanatory explain themselves: 🖥 point at them for a
tooltip; 📱 a short text is below each setting.

The first time you connect, the app asks for access to the microphone and your location
(📱 and for notifications), and over Bluetooth for Bluetooth. You can use it with any of
them denied: the functions that need one say so and offer **Open Settings**.

## Connecting the radio

<img src="site/img/screens/iphone-settings-light.webp" width="250" alt="The settings of an iPhone, with the connection on top">

Without a connection, the memories show it where **Push to talk** stands: choose the radio under **Radio** and
click **Connect** (🖥 or press Return, or ⌘K in the *Radio* menu). 📱 On iPhone and iPad, ⚙ **Settings** has the same
under *Connection*, together with the state of the connection:

- **Bluetooth:** power on the radio. Once Bluetooth access is settled, at your first
  connection, the app looks for radios while nothing is connected and lists them under **Radio**, each with its name and the end of its ID.
  Choose yours, and the app remembers it for the next start. *Bluetooth (first
  radio found)* connects to whichever kv4p HT it finds first. Allow Bluetooth
  access when the system asks.
  The radio serves one Bluetooth connection at a time, so disconnect other apps
  first.
- **USB (🖥 only):** connect the radio by USB cable; it appears as
  `USB cu.usbserial-…`. The app restarts the radio when connecting, so it
  reports itself.
- **Simulator:** a built-in simulated radio, to try the app without hardware. While it
  is chosen, ⚙ **Settings** has a **Simulator** page: its band, its firmware,
  the power switch, the radio module and whether it answers, which apply at the next
  connection and are locked while connected. The app remembers that the simulator was
  chosen. Each connection starts with squelch 3, as with its fixed frequency. It behaves like a real radio: 🖥 on the Mac,
  **Update firmware…** runs a simulated update with the chosen firmware; 📱 on iPhone and iPad, a firmware other than the one
  for this app fails the connection and shows the same messages as a real radio, without an update. **Simulator actions** are greyed out until it is connected. Then they set a received signal, ramp it through all
  strengths up and down, lose the connection, receive APRS test packets and receive a test card as an SSTV image in
  one of the five modes the app decodes, which takes as long as a real one (36 s for Robot 36, 3 min for PD 180) and
  shows on the SSTV page; **Stop SSTV image** ends it in the middle. A weak signal
  is quiet noise, out of which the tone grows up to S9; a real FM signal stays equally
  loud and only gets less noisy. Each squelch level opens from the same S value on.
  The station you write to over the simulator answers as *Answer to messages* says: with an acknowledgement after
  2 s (the default), also with a reply after the time set in *Reply after*, by rejecting it, or not at all, which lets
  a message fail to try *Send again*. A long *Reply after* gives time to put the app in the background and see the
  notification. These take effect at once.

**Connect at start**, on by default, connects to the radio chosen last when the app starts: 📱 in ⚙ **Settings**
under *Connection*, otherwise under *Radio*. It does so only for a radio you chose, or the simulator, not for
*Bluetooth (first radio found)*, which could be anyone's, and not over USB.

After connecting, the app shows the firmware version, RF module (VHF/UHF) and
frequency range. The status *Connected, applying settings…* means the radio has not yet
confirmed the latest change. **Disconnect** ends the session; the radio keeps its
settings. It is in ⚙ **Settings** under *Connection* (🖥 under *Radio*), 🖥 and on a wide 📱 iPad at the top right of
the header, and 🖥 in the *Radio* menu (⌘K).

If the connection fails or is lost, the app tells you once, and not when you
disconnect yourself:

- 🖥 A dialog opens, and the status bar at the bottom of the window shows the reason.
  While the app is in the background, its Dock icon also bounces.
- 📱 The reason shows in red at the bottom of the screen, where **Connect** offers to try again, and in
  ⚙ **Settings** under *Connection*. In the background, you also get a notification if you allowed it.

## Receiving

- **Frequency:** type it in MHz and press Return (📱 **Done**). Before the radio is connected, the field shows
  `---.----`. As in the Android app, `1467`
  becomes 146.7 MHz and frequencies outside the module range are set to the
  nearest limit. RX and TX use the same frequency (simplex); repeater offsets come
  with memories. Frequencies show the decimal separator of your language, and you can type a comma or a point.
- **Step the frequency:** a digit changes in the channel raster, 12.5 kHz with a narrow and 25 kHz with a wide
  bandwidth.
  - A digit at or above the raster steps by its value and goes to the nearest channel. A lower digit steps by one
    channel.
  - The steps carry over (145.995 + 10 kHz = 146.005 MHz) and stop at the limits of the radio.
  - The radio tunes at once. While you transmit, the frequency stays as it is.
  - A step leaves the memory, so its name above the frequency goes. The line stays, and the frequency does not move.
  - 🖥 Scroll over a digit, which is highlighted. In the field, ↑ and ↓ step the digit at the cursor.
  - 📱 Swipe up or down on a digit. **−** and **+** beside the frequency step by one channel, and repeat while you hold
    them.
  - For a station a little off the raster, step by the digit exactly: 🖥 hold ⌥, 📱 hold the digit for a moment before
    you swipe.
  - With VoiceOver, swipe up or down on the frequency to step it by one channel.
- **Bandwidth:** 12.5 or 25 kHz. **Squelch:** 0 (open) to 8. With 0, the speaker is always on, also without a
  signal; the settings warn about it in red.
- **TX/RX tone (CTCSS):** one of the 38 standard tones or *None*.
- **High power** and the **audio filters** (pre-emphasis, high-pass, low-pass).
- **S-meter:** S0…S9, then S9+20 to S9+60, and *Overload*, also as text. The bars are
  yellow up to S3, green up to S9, orange above S9 and red at overload. The mark over
  the bars shows the squelch level you set.
  Drag on the bars to change it: 📱 hold for a moment until it vibrates, then drag;
  🖥 drag or click directly. The level shows to the right of the bars and applies when
  you let go. While you transmit or scan, the squelch cannot change. VoiceOver reads the
  S-meter as a slider of the squelch: it reads the level and the squelch, and changes the
  squelch by one step up or down.
- **Squelch indicator:** a green speaker while a signal is received and played, a
  crossed-out speaker otherwise. The radio mutes the audio itself while the squelch
  is closed.
- **Volume:** the slider in the header (📱 on an iPhone, in ⚙ **Settings** under *Audio*) sets the playback volume in the app; the
  Mac's own volume applies on top. The audio plays on the current output device
  and moves along when you plug in headphones.
- 📱 On iPhone and iPad the audio plays on the speaker, or on a connected headset
  (wired or Bluetooth). Other apps keep playing. A phone call pauses the radio's
  audio; it continues when the call ends.
- 📱 **In the background:** while the radio is connected, reception goes on
  when you lock the screen or switch to another app. This includes the audio,
  APRS, digipeating, the iGate and, with *Beacon in the background* on, position
  beacons. The system then shows its location indicator. Disconnect to save the battery.
  With the switch off, beacons wait until the app is on screen again.
- 📱 **Other audio:** while the squelch is open or you transmit, podcasts of other apps
  pause and music gets quieter. They return once the squelch has stayed closed for the
  time set under **Resume after**, 3 s by default. Choose it in ⚙ **Settings** under
  *Other audio*: *Pause podcasts, lower music*, *Lower all* or *Keep playing*.
  - No received audio gets lost. While other apps play, it comes up to a second late,
    as the system stops the audio for each switch.
  - PTT pauses all other apps, also music and with *Lower all*, so that nothing goes on
    air. This takes up to a second; while no other app plays, PTT stays instant. They
    return after the same time. With *Keep playing* they go on, and the microphone can
    send them on air, so the settings warn about it.
  - A received APRS packet counts too, as the app cannot tell it from voice. With
    frequent packets, choose *Keep playing*.
  - With squelch 0 the squelch is always open, so only transmitting does this.
  - Podcast apps decide themselves whether they continue. If one stays paused, choose
    *Lower all*.
- 🖥 **Other audio:** choose *Mute other apps* in ⚙ **Settings**, under *Audio*. While
  the squelch is open or you transmit and another app plays, all other apps are silent,
  also browsers; the radio stays audible. They return after the time set under **Resume
  after**, 3 s by default.
  - This needs no permission, and the app records nothing.
  - Other apps keep running silently, so a video or podcast goes on without being heard.
  - By default, on *Keep playing*, they go on, and the microphone can send them on air.
- **Simulator:** *Received signal* in ⚙ **Settings** under *Simulator* plays a 1 kHz tone with the squelch
  open.

## Transmitting

Transmitting requires a license and an antenna or dummy load.

- **Push to talk:** hold the button at the bottom (📱 it vibrates when the
  transmission starts and ends) while you speak; release it
  to return to receive. It turns red while PTT is pressed and shows *On air* once
  the radio transmits. Without microphone access, a text replaces the button.
- 🖥 **Space bar:** holding it transmits as holding the button does, while the main window is in front and no text
  field takes the typing. The transmission ends when you let go, or when another window or app comes to the front.
  The *Radio* menu names the key.
- **Sticky PTT:** each click starts or ends the transmission, as in the Android
  app; 🖥 so does each press of the space bar.
- **Mic gain boost:** *None*, *Low* (×1.5), *Med* (×2) or *High* (×2.5); use it
  if others hear you too quietly.
- **High power** is in ⚙ **Settings** under **Radio**.
- The app only transmits inside the ham band: 144–148 MHz with a VHF module,
  420–450 MHz with a UHF module, including half the bandwidth at both edges.
  Narrower limits can be chosen in ⚙ **Settings** under **Radio**, **Frequency limits**. Otherwise the screen shows
  *Can't transmit here*, with the allowed range. On 144.0000 MHz, half of the channel
  would lie outside the band, so with 25 kHz the first allowed frequency is 144.0125 MHz.
- 📱 A phone call, or a headset that is unplugged or switched off, ends the
  transmission.
- Safety stops: the app ends a transmission after 3 minutes; the radio itself
  ends it when no audio arrives for about 0.8 s (e.g. when the connection drops)
  and after 200 s.
- After a transmission the received audio fades in again over about one second,
  as in the Android app.

## Callsign and listen-only

At a start without a callsign, the app asks for it, or you choose **Listen only**. You can
change both later in ⚙ **Settings** under *Station*. A transmission needs an amateur radio
licence.

- **With a callsign:** everything is available. The app does not check what you enter.
- **Listen only:** the app does not transmit: no PTT, access tone, APRS messages,
  acknowledgements, beacons or digipeating. Reception, memories and the scan work as usual.
  With a callsign, the iGate and the APRS-IS feed stay available. A beacon or digipeating
  you turned on stays set, and works again once you turn *Listen only* off.
- **Without a callsign:** nothing goes out at all, also not to the iGate. Removing the
  callsign ends a transmission at once, and unless *Listen only* is on, the settings warn
  in red.

## Opening a repeater

Some repeaters open only on a tone. Choose it in ⚙ **Settings** under *Transmit*, *Repeater access
tone*: 1000, 1450, 1750 or 2100 Hz, off by default, its length, and the wait before it. A
memory can have its own tone and length, or use the settings, which is the default.

**Hold** the **Tone** button next to PTT on the memories page:

- The transmitter starts, and once the radio reports that it transmits, the set wait
  passes in silence. Then the tone goes out for the set length, on air and on this device,
  and the transmitter stops by itself, also if you still hold the button.
- Releasing earlier stops at once, and the app says that the repeater may not have opened.
  The next press removes this message.
- The button shows the frequency of the tone; 📱 on an iPhone below a symbol of a tone burst.
- If the radio does not transmit within 2 s, the app stops and says so.
- 📱 The iPhone vibrates all the time while the button is held.
- 🖥 Holding ⌥ and the space bar sends the tone as holding the button does.
- The microphone stays closed, so other apps keep playing. Sticky PTT has no effect on the
  button, and the frequency limits apply.

The button shows with a tone chosen, a connected radio, the microphone permission and
analog voice.

## Memories and scanning

<img src="site/img/screens/iphone-scan-light.webp" width="250" alt="A scan through the memories, stopped on a signal">
<img src="site/img/screens/iphone-settings-memories-light.webp" width="250" alt="The memories, their groups and the imports in the settings">

The memory list is next to APRS (on an iPhone, in the **Memories** tab).

- **Tune:** click (📱 tap) a memory; 📱 a checkmark marks the active one. The radio switches to its frequency, repeater
  offset (TX = RX ± offset) and tones.
- **Only what the radio receives:** memories may be for 2 m or 70 cm. With a radio connected, the list shows only
  those its module receives, and a line below it says how many it hides. Before you connect, it shows all of them.
  ⚙ **Settings** → *Memories* always shows all. The memory form takes both bands, and notes when the connected
  radio cannot receive the frequency.
- **Add:** **+** creates a memory from the current frequency. **Edit…** and
  **Delete** are behind the ⋯ button of each memory. Deleting always asks first. A
  memory has a name, a kind, frequency, offset (none, down or up, in whole kHz, default 600), TX and
  RX tone, an optional group, a comment, a position and *Skip during scan*. With an offset, the form shows
  where the memory transmits.
- **Kinds:** a memory is a *frequency*, a *repeater* or a *beacon*, an automatic station that only sends a beacon.
  New memories are frequencies; changing the offset does not change the kind. The list and the choice of kind
  mark a frequency with a dial, a repeater with an antenna and a beacon with a rotating light, and the list shows the
  comment below the frequency (not with the
  largest text sizes). Memories from an earlier version became repeaters if they had an offset, otherwise frequencies.
- **Position:** latitude and longitude in decimal degrees, such as `52.51667`, with the decimal separator of your
  language: north and east positive, south and west negative. Enter both or neither.
- **Groups:** the **Group** picker above the list shows one group or all memories.
  **Scan** and **+** are next to it.
- **Scan:** steps through the memories shown, in order, and stays on a memory
  while a signal opens the squelch. It moves on 250 ms after the squelch closes.
  It skips memories marked *Skip during scan* and those outside the module
  range. With squelch 0 it scans with squelch 7, as in the Android app; **Stop
  scan** restores your squelch. Transmitting or tuning by hand ends the scan.
- **Memories** in ⚙ **Settings** shows the groups, and a group its memories.
  Drag a row by its handle to sort: the groups, or the memories inside a group. The main
  list, the **Group** picker and the scan follow this order. A group exists as long as
  it has a memory. A memory's ⋯ button moves it to another group, and **Select** in the
  ⋯ menu at the top moves or deletes several at once. The same menu renames or deletes
  the group; deleting asks whether its memories go too or stay without a group.
- **RepeaterBook import:** **Import from RepeaterBook** in ⚙ **Settings** under *Memories* asks for a
  CSV export, which you download from [RepeaterBook](https://www.repeaterbook.com) in
  your browser (US or international format).
- **DARC import:** **Import from DARC**, next to it, asks for the CSV export of a list from the
  [DARC repeater lists](https://relaislisten.darc.de), which you download in your browser (UTF-8 or
  Windows-1252). It imports FM repeaters and beacons: an entry without a mode counts as FM, and one that names FM
  among others, such as *FM/DMR*, too. The call becomes the name, *Info* the comment, and the position, offset and
  CTCSS tone come along. *Set the access tone* (on by default: 1750 Hz for 3 s) gives the new repeaters the tone
  most German repeaters need.
- **Both imports** need no connected radio and take 2 m and 70 cm. A memory the group already has (same name and
  frequency) is completed: it gets a missing comment, and a position if it has none or only half of one. What you
  set stays. The preview names what it would add and complete. It also says how many entries it leaves out: of
  another mode, outside 2 m and 70 cm, or already complete in the group. Both ask *Add to a group*, on by default:
  choose a group or a new one, named after the file at first. Turned off, the memories go without a group.
- Memories are stored on this device.

## APRS

<img src="site/img/screens/iphone-packets-light.webp" width="250" alt="The list of APRS packets">
<img src="site/img/screens/iphone-chat-light.webp" width="250" alt="A chat with another station over APRS">

The **APRS** tab lists the APRS packets the radio decodes on air, newest
first: positions, messages, weather reports, objects, status reports and
station capabilities. Repeats of the same packet within 30 seconds (numbered
messages: 30 minutes) are counted (×2, ×3, …) instead of listed again. Packets
relayed by another station (third-party) show *via* that station. Tune to the
APRS frequency of your region (e.g. 144.800 MHz in Europe, 144.390 MHz in North
America). The icon of a packet shows its APRS symbol, and the line below names it, along with the
radio if a Mic-E packet says which one it is, such as *Car · Yaesu FT5D*. For the details, 🖥 point at
the icon or 📱 hold it. The line also says what else a packet is, such as a bulletin, a status report or
telemetry, and marks those only from the internet, those your radio digipeated, and objects their owner
removed, which are crossed out. A weather report shows only what the station sends, and a repeater object
its frequency, offset and range. Telemetry and queries are named and shown as they arrive. The coordinates of a station open Apple Maps with a pin named after it. Once your
position is known, the distance and direction from you stand below them, such as *12.3 km NE*, in
the units you chose under ⚙ **Settings**, *APRS*, *Units*: those of your system by default, or metric
or imperial, also for the weather. Pressure stays in hPa; very near stations show no direction. Before you have decided on location
access, **Show distances** at the top of the list asks for it. Without access, the list works as
before. The list stays when the app ends: see *History* below. **Over the list**, at the bottom right, float two buttons.
**Filter** (the lines in a circle, filled while a filter is on) opens a panel, a sheet on iPhone, that stays open
while you change several: **Callsign** finds a callsign in the sender or recipient, over everything stored, and ⓧ
clears it; **Only for me** shows only messages from or to your callsign, with any SSID; **Types** narrows the list
to the types you switch on, each with its symbol in the list, and with none on, all show. While a filter is on, a
line above the list names it, and **Clear filter** there ends it. **Export** (the box with the arrow) saves what the list shows, also what is stored, as CSV or as raw packets. The app remembers
the filter on this device. ⚙ **Settings**, *APRS*, *Packets* shows the same list over the full height,
with a filter of its own, so that looking through the history leaves the main page as it is.

**Messages** (licence required): enter your callsign in ⚙ **Settings** under *Station* (the app
ships with none and remembers yours), then a recipient and the text below the APRS list,
then press Return or **Send** (the blue circle with the paper plane, grey while there is nothing to send). Without a
recipient, as *To: all* in the empty field says, the message goes out as the bulletin BLN1CQ. Without a connection, or without a callsign, the list and a chat show why in place of the line to
write, such as *Connect the radio to send.*

- The message is sent on the current TX frequency, via WIDE1-1,WIDE2-1, only
  while the radio receives (not during PTT or a scan) and inside the ham band.
- Messages to a station are numbered and repeated after 15, 30, 60, 120 and
  240 seconds until the station acknowledges them. The symbol next to the
  message shows the state: waiting, delivered, rejected or not delivered.
  Tuning to another frequency ends the repeats (*not delivered*), as in the
  Android app.
- Numbered messages to your callsign are acknowledged automatically after one
  second.
- `|`, `~` and `{` are sent as spaces; text and number together are limited to
  67 characters.

**Chats:** the switch at the top of the APRS page changes between *Packets* and *Chats*; 📱 on an iPhone or in a
narrow iPad window, they are pages of their own. *Chats* has one chat for
each station you wrote with, with its SSID, newest first, and the number of unread messages. A chat shows the
messages in the order they were written, yours on the right with their delivery. A tap on such a message in the
packets opens its chat. Messages to and from you stay as long as ⚙ **Settings**, *APRS*, *History*, *Keep messages
for* says, without limit by default; with *Keep packets* off, chats end with the app.

**Writing in a chat:** the line at the bottom of a chat sends to its station, with a counter that stops at 61
characters, as the message's number takes the rest of APRS's 67. *New chat* at the top of the list starts one with a
callsign, with its SSID if it has one. A message that was not delivered shows *Send again*; it is never sent again by
itself, and the new one takes its place in the chat, while the packets keep both. Holding a message (right-click on
the Mac) deletes it, and the trash button at the top deletes the whole chat, also from the packets, after a question.
Messages go over the radio; a station seen only on the internet gets them only if an iGate passes them on.

**Answering and new messages:** a tap on a message to others fills in its sender as the recipient, and *Reply* in
the ⋯ menu of its row does the same, also from the *Packets* page. The number on the APRS page (📱 on the *Chats* symbol), and on *Chats*,
shows unread messages to your callsign, with any SSID, until you open their chat. While the app is in the background, each of them
brings a notification with its sender and text. The app must be running for this, so nothing arrives after it has
ended. A tap on the notification opens its chat. *Notify about messages to me* under ⚙ **Settings**, *APRS*,
*History* turns this off.

**If something goes wrong:** the app keeps a log on your device, with frequencies and times but without callsigns, message texts or positions.
⚙ **Settings**, *Logging*, *Live log* shows what is being logged as it happens: you can search (ⓧ clears it), filter by level
and category in one panel, pause and copy. On the same page, *Report a problem* shows a report, which you can share or attach to a
GitHub issue after looking through it. Issues are public. Nothing leaves your device without you. There you can
also delete the log, and turn on *Detailed logging*, which ends by itself after a day. After a crash, the app asks once whether to report it.

**History:** under ⚙ **Settings**, *APRS*, *History*, *Keep packets* keeps the list across restarts, for 1, 7
or 30 days or without limit, 30 by default. The packets stay on this device and are not synced. Packets only
from the internet can be many, so they stay only with *Keep internet packets* on; messages to or from you
always stay. The box on a row tells you: filled means the packet is stored, empty means it goes when the
app ends. The list shows the newest 500; **Load more** at its end brings older ones. The ⋯ button of a
row deletes that packet at once, and *Delete all packets* in the settings all of them, after a question. A message
that had no acknowledgement when the app ended shows as not delivered, and is not sent again.

**Position beacon** (licence required): choose how often under *Every*, from 2 to 60 minutes, 5 by default.
All stations share the frequency, so choose no more often than you need. 📱 *Beacon in the background*, on
by default, keeps it going with the screen locked. If your position cannot be found, one notice says so,
and another only after a beacon has worked in between. Turn on *Position beacon* in ⚙ **Settings** under *APRS*,
where digipeating and the APRS-IS switches are too. The app sends your position right away and then every five
minutes, as long as the radio is connected and receiving. Choose the symbol
others see (phone, car, house, …) and, under *Position accuracy*, round the position
to about 50, 100, 500 or 1000 m. While the beacon is on, the APRS list says so. Your own beacons appear in the list. Beacons go out on the current TX frequency, or
on the APRS frequency chosen next to the symbol (144.390 … 145.825 MHz); the
radio returns to its frequency afterwards.

**Digipeat** turns the Mac into a fill-in digipeater: packets whose next hop is
`WIDE1-1` or your callsign are repeated once, with your callsign in the path.
This transmits without you pressing anything; only turn it on where a
digipeater is useful.

**APRS-IS** (internet, needs your callsign):

- *Show nearby APRS-IS packets* adds packets from the internet around your
  position (50 km) to the list; they are marked as internet-only. Without a known
  position, the server uses your last reported position.
- *iGate* passes the packets your radio receives to APRS-IS, and your own
  messages and beacons too, so stations elsewhere see them. Packets from the
  internet, marked NOGATE or RFONLY, and queries are not passed on.
- Both use `rotate.aprs2.net` and reconnect by themselves; the label next to the
  switches shows whether the app is connected. The feed works without a radio.

## Map

<img src="site/img/screens/iphone-map-light.webp" width="250" alt="APRS stations and repeaters on the map">

**Map** shows your memories that have a position, such as the repeaters imported from the DARC lists, and the APRS
stations heard, with Apple's maps.

- **Map** and **List**, the switch floating at the top left, with a folded map and a numbered list, choose how the
  points show. The other buttons float at the bottom right, so that the map and the list have the full height.
- **Layers** (the stacked squares) opens a panel, a sheet on iPhone, that switches the **Repeaters** (blue),
  **Frequencies** (green) and **Beacons** (orange) on and off, from all groups. Frequencies are off at first, as most
  of them have no fixed place. The panel stays open while you change several; **Done**, a tap beside it or Esc
  closes it.
- **Band**, also under *Layers*, chooses what the map shows: **Radio's band**, at first, shows only the band of
  the connected radio, and 2 m and 70 cm while none is connected. **2 m** or **70 cm** shows that band, and
  **All** also memories of other bands, such as 6 m. A marker reads *2m* or *70*, or a dot for another band.
- **APRS stations**, also under *Layers*, shows each station and object heard at its last position, with its APRS
  symbol: those heard within **Heard within**, 1 hour at first, from the packets kept as well. Only packets with a
  position count, so a station that only sent messages is not there. Without APRS, the stations go.
- **Your position** is the blue dot. The map does not follow it: the arrow button of the map centres it. While
  the app has not asked for your location yet, the arrow at the bottom right asks. The position stays on your device and
  is read only while the map is on screen.
- The map shows all its points and your position, also after a change of the layers or the band. Once you move
  it, it stays where you moved it; **Show all** (the frame with a dot) brings all of them back into
  view.
- **Tap a marker** to see the memory's frequency, comment and distance. **Tune** tunes the radio to it, while the
  radio is connected and receives it.
- **Tap a station** to see when it was heard, how far it is and its comment. **Packets** shows its packets, and
  **Chat** opens a chat with it.
- The **List** shows the same memories and stations, the nearest first, with their distance and direction;
  it is easier with VoiceOver. Tap a memory to tune to it, or a station to see its packets.

The map needs the internet; without it, only the parts seen before show. Map and list, the layers, the band and the time
window stay on this device. You can switch the map off in ⚙ **Settings → Pages**.

## SSTV

**SSTV** (slow-scan television) receives images sent as tones, such as those the ISS sends on 145.800 MHz from time
to time. While the radio is connected, the app decodes the audio it receives, on every page and, on iPhone and iPad,
with the screen locked; tune to the frequency and wait.

- An image starts with its **VIS code**, which names the mode: Robot 36 and 72, Martin 1 and 2, Scottie 1, 2 and
  DX, Wraase SC2-180 and the PD modes. The page shows it as it builds up, with the mode and the lines received.
  Lines without a VIS code, from a transmission that started before you tuned in, start no image.
- An image that does not end, because another one starts or no new lines arrive for 5 seconds, goes into the gallery
  as far as it came, if at least a tenth of it arrived. **Discard** below the image under way throws it away.
- A complete image goes into the **gallery** below, newest first, with its mode, time and frequency. Tap one to see
  it large, to **share** it, for example to save it to your photos or send it on, to **delete** it, or to send it
  back on air with **Send Back…**, in its own mode where the app sends that one; on the Mac, a right-click on an
  image offers sharing and deleting too.
- In the background, a received image brings a **notification**; a tap on it opens the page.
- The images stay on this device and are not synced. ⚙ **Settings → SSTV** chooses how long they stay, 30 days at
  first, whether images bring notifications, and deletes all of them.

**Sending an image:** **Send an Image…** at the top of the page opens a sheet.

- **Choose from Photos…** takes a photo from your library, without asking for access to it; on iPhone and iPad,
  **Take Photo…** uses the camera, and on the Mac, **Choose File…** opens an image file.
- The preview shows the image as it goes out. Drag the photo to choose its section, and pinch it or move **Zoom** to
  come closer.
- **Texts** stand anywhere on the image; your **callsign** is there from the start, at the top left. **+** beside
  *Texts* adds another line, such as *CQ* or a report, of up to 60 characters, up to ten texts; **−** in front of a
  text deletes it. Drag a text in the preview, or choose its **Place**; the arrow behind a text, or tapping it in the
  preview, shows its size, colour and outline below it. A text too wide is made smaller.
- The button beside a text **inserts** what the app fills in when the image goes out: your callsign `{call}`, the date
  `{date}` and time `{time}` in UTC, the radio's frequency `{freq}`, and your locator `{locator}` with six characters,
  for which the app asks for your location. What is not known then is left out; the sheet says so.
- **Mode** chooses Robot 36, Martin 1, Scottie 1, PD 120 or PD 180, with how long each takes on air, from 36 s
  for Robot 36 to about 3 minutes for PD 180.
- **Send** closes the sheet, and the page shows the image, how long it still takes and **Stop Sending**, which ends
  the transmission at once.

**Templates** prepare images at home, without a radio, so that at the site you only choose one and send it:

- **New Template → Image…** opens the same sheet, with the **Name** at the top. Give it a name and choose **Save as New
  Template**: on the Mac in the row of buttons at the bottom, on iPhone and iPad in the bar at the bottom. An image you
  are about to send can be kept that way too; its name is further down. Without an image or a name, the sheet says what
  is missing. Saving sends nothing.
- The templates stand on the SSTV page as they would go out now; a series shows the images in it. Tap one to open it:
  **Send** sends what you see and leaves the template as it was, so you can add a report for one station; **Save
  Changes** keeps your changes.
- Hold a template, or right-click it on the Mac, to edit, duplicate, move or delete it. If the file of its photo is
  lost, hold the image in the open template, or right-click it on the Mac: **Export Photo…** on the Mac, or **Share
  Photo…** on iPhone and iPad, gives it back as the template keeps it: without the texts, at most 1280 pixels on its
  longest side. The menu of the template has it too.
- A template holds a copy of the photo, so it needs neither the photo nor the internet. With *iCloud sync* on,
  templates reach your other devices: prepare them on the Mac, send them with the iPhone.
- **Show a received image** adds a frame for a **reply**: at **Send Back…** of a received image, choose the template, and
  the image stands in its frame. Drag the frame to move it. Without a received image, the frame is left out.

**Series** send several templates one after the other, such as a CQ card and two photos:

- **New Template → Series…** makes one: **+** beside *Images* adds templates in order, one also more than once; the
  arrows behind an image, or dragging it, change the order, and **−** in front of it removes it. Choose the **Pause**
  between two images, at least 30 s for the radio to cool down, and the number of **Rounds**, up to 20. The sheet shows
  how long it takes. **Save as New Template** keeps a series under its name, and **Save Changes** keeps the changes of
  one you opened.
- **Send Series** starts it. The page shows which image it is at. After each pause, the next image waits until the
  squelch has been closed for a moment; with the squelch open at 0, it cannot tell and goes on. If the frequency is
  not free within 5 minutes, or the connection changes, the series ends and the page says so.
- **Stop Series** ends it at once. Stay with the radio while it runs. Played as sound, a series needs the app open.

Sending needs your callsign and a frequency where you may transmit, not listen-only mode, and analog FM: with FreeDV
on, the button stays off and says why. The app's own safety stop after 3 minutes does not end an image; the radio's
own limit of 200 seconds does, which all five modes fit into.

**Without a radio**, SSTV works by sound, between two devices in a room or beside any other receiver:

- **Listen with Microphone** on the SSTV page receives images with the microphone, until **Stop Listening**. It never
  starts by itself, and goes on on other pages and, on iPhone and iPad, with the screen locked. A call or connecting
  a radio ends it. The sound is only decoded, not stored.
- In the sheet of **Send an Image…**, **Play** takes the place of **Send** and plays the image on the loudspeaker, the
  headphones or whatever the device plays on. It needs no callsign. **Stop Playing** ends it. Listening pauses
  meanwhile.
- Put the devices close together, turn the volume up and keep the room quiet; echo and voices disturb the image. An
  image that is cut off is drawn on as noise: **Stop Listening** keeps the part received, **Discard** throws it away.

You can switch SSTV off in ⚙ **Settings → Pages**: the page goes, and the app no longer decodes the audio.

## FreeDV digital voice

<img src="site/img/screens/iphone-settings-radio-light.webp" width="250" alt="The radio settings, with the voice mode FM or FreeDV 2400B">

FreeDV 2400B is digital voice on FM radios: the radio's firmware runs the
modem, the app encodes and decodes the speech with Codec2.

- Set **Voice mode** to *FreeDV 2400B* in ⚙ **Settings** under *Radio*. The firmware for this app has the
  modem it needs.
- Receiving: the squelch opens only for FreeDV signals; analog stations are not
  heard in this mode. The S-meter shows the signal quality.
- Transmitting (licence required) works like analog voice: PTT, mic gain and the
  same frequency limits. Stations need FreeDV 2400B to understand you.
- The radio keeps the setting while it is on, also when the app reconnects;
  after a restart it is analog again. Switch back to *Analog* for normal FM.
- Try it without a second radio: connect the **Simulator**, choose FreeDV 2400B
  and choose a *Received signal* in ⚙ **Settings** under *Simulator*; you hear a vowel-like test sound.

## Settings

<img src="site/img/screens/iphone-settings-simulator-light.webp" width="250" alt="The settings of the built-in simulator">

⚙ **Settings** opens an overview of pages: a sidebar on the Mac, a list on iPhone and iPad.
A short text below a setting explains it. 📱 On iPhone and iPad, the list starts with
*Connection*: the radio, the state of the connection, **Connect** or **Disconnect** and *Connect at start*. While
the simulator is the chosen radio, its page follows in a group of its own.

| Page | What it holds |
|---|---|
| **Station** | Your callsign, listen only |
| **Pages** | Which parts of the app there are: APRS and the map |
| **Radio** | Bandwidth, squelch, tones, high power, voice mode, audio filters, frequency limits, firmware |
| **Transmit** | Sticky PTT, mic gain boost, repeater access tone |
| **Audio** | 📱 The volume on an iPhone, and what other apps do while the radio is busy |
| **APRS** | Packets, position beacon, units, history, digipeating, iGate, APRS-IS feed |
| **Memories** | Groups and memories: sort, edit, import |
| **Simulator** | The simulated radio; only while it is the chosen radio |
| **About Pocket Ham** | 📱 Version, licences and what's new; on the Mac in the **Pocket Ham** menu |

**Pages** keeps the app simple for those who do not need all of it. **APRS**, on by default,
switches APRS off as a whole: the packets, the chats and the APRS page of the settings go, and the app
receives and sends no APRS at all: no position beacons, also not in the background, no messages or their
retries, no acknowledgements, no digipeating and no APRS-IS. Your other APRS settings and the packets kept
stay, and apply again when you switch APRS on. **Map**, on by default, removes the map page; the app then reads
no position for it. Both switches stay on this device.

**iCloud sync**, in its own group under *Station* and on by default, takes your memories and groups, your SSTV templates, your callsign, sticky PTT, the access
tone, the APRS symbol, position accuracy, beacon frequency and interval, the units and the
frequency limits to your other iPhones, iPads and Macs with the same Apple ID. A change can take a
while to arrive. The radio, the memory group, other audio, mic gain, listen only and the
switches for APRS, the map, the beacon and the background, digipeating, the iGate and the APRS-IS feed stay on each device.
For memories, a change of the switch takes effect at the next start. If two devices change the
same field at once, the later change counts. The same memory on two devices becomes one once it
is alike in everything; memories that differ stay apart. Without iCloud the app works as before
and says so below the switch. **Settings last synced** shows when this device last exchanged settings with
iCloud, and **Memories and SSTV templates last synced** when a sync of those last finished. The two run
separately, so each has its own time; the system decides when they reach
your other devices.

The radio keeps its own settings (frequency, bandwidth, squelch, tones, power,
filters, voice mode) and reports them when the app connects. The app remembers
its settings between launches:

- **⚙ Settings → Transmit:** sticky PTT and mic gain boost; without a radio, the settings
  that need one say that they are not available.
- **⚙ Settings → Radio:** the **Frequency limits**: 2 m from
  144 MHz to 148 or 146 MHz, 70 cm from 420 or 430 MHz to 450 or 440 MHz, as in
  the Android app. The app transmits only inside the band of the radio module.
- **⚙ Settings → Station:** your callsign.
- **⚙ Settings → APRS:** position beacon with symbol, accuracy and frequency, digipeating,
  iGate and the APRS-IS feed.
- **APRS list:** the list filter.
- **Memories:** the group shown.

**Pocket Ham → About Pocket Ham** (📱 at the end of ⚙ **Settings**) shows the version, build and commit of the app, and the licences of everything it contains
or is ported from, with the licence texts. **What's New** there shows the
[changelog](../../apple-src/App/KV4PHT/CHANGELOG.md): what changed in each TestFlight build, newest first. After an
update, the app shows once what is new in that build; after the first installation it does not.

For reduced motion and live captions use the system settings (System Settings →
Accessibility); the Android app's own switches for them are not needed on the
Mac. Grey texts and symbols, such as hints, values, the titles of sections and the kind of a memory, are in a darker
grey than the system's, so that they stay readable. Buttons, links and red, orange or green texts are in darker
colours than the system's for the same reason; on the Mac, buttons keep the accent colour chosen in System Settings.
The markers of the map are a darker blue, green and orange than the system's, so that the *2m* or *70* on them is
easy to read.

## Firmware updates

<img src="site/img/screens/mac-settings-radio-light.webp" width="600" alt="The radio settings on the Mac, with the firmware update">

The app needs the firmware for this app, and warns when the radio has another or none
(*The radio needs a firmware update.*). 🖥 The dialog and the main window then offer **Open
Settings**, which leads straight to the update.

- 🖥 Connect the radio by USB, select it under **Radio** and choose **Update
  firmware…** in ⚙ **Settings** under *Radio*, then choose a firmware and **Flash**. The app verifies it, in less than a minute, and the status bar shows the progress. Do
  not disconnect the cable until *Firmware updated and verified.* appears. If an
  update fails, simply start it again: the radio's bootloader is always there.
- 🖥 The app contains two firmwares, and neither needs an internet connection:
  - **Nightly build, for this app** (preselected): sound, USB and Bluetooth LE work. It is a
    development build of the kv4p HT project. The window shows its build time, commit and
    SHA-256; the app offers it only if the checksum matches. The app reconnects afterwards.
  - **Firmware 17, only for the Android app:** for going back to the Android app. It has no
    Bluetooth LE, and this app does not connect to it, as it would have no sound and
    PTT would transmit silence. The app stays disconnected and says that the radio is set up for
    Android; you can come back at any time with the nightly build.
- Neither changes the radio's board configuration.
- 📱 Updating from iPhone or iPad is not possible. As such a radio has no Bluetooth LE, the app
  cannot connect to it and points to a Mac with this app, the Android nightly app and this
  section. The project's [web flasher](https://kv4p.com/firmware.html) offers only firmware 17,
  which does not help here.

## Troubleshooting

| Message | What to do |
|---|---|
| *The radio did not answer.* | Switch the radio on; it needs the firmware for this app. |
| *Firmware … is too old.* | Update the firmware (see [Firmware updates](#firmware-updates)). |
| *This radio has the firmware for the Android app…* | Update it to the firmware for this app (see [Firmware updates](#firmware-updates)). |
| *The SA818 radio module did not respond.* | Restart the radio. The app sends no settings in this state, because the firmware would stop responding. |
| *This device is not a kv4p HT, or its firmware has no Bluetooth LE service…* | Update to the firmware for this app ([Firmware updates](#firmware-updates)). |
| *Bluetooth access is not allowed.* | 🖥 System Settings / 📱 Settings → Privacy & Security → Bluetooth. |
| *… cannot be opened.* | Close other apps that use the USB port. |
| *Microphone access is not allowed…* | 🖥 System Settings / 📱 Settings → Privacy & Security → Microphone, then press PTT or **Listen with Microphone** again. |
| *The microphone could not be started.* | Press PTT or **Listen with Microphone** again. If it stays, another app may be using the microphone, or restart the app. |
| *The audio was interrupted. Start again to go on.* | A call or another app took the audio while the app listened for SSTV images or played one. Start it again on the **SSTV** page. |
| *Set your callsign to send APRS messages.* | Enter your callsign in ⚙ **Settings** under *Station*. |
| *Connect the radio to send.* | Connect the radio: on the memories, or in ⚙ **Settings**. |
| *Set your callsign to transmit.* | Enter your callsign in ⚙ **Settings** under *Station*. |
| *Listen only: this app does not transmit.* | Turn *Listen only* off in ⚙ **Settings** under *Station*. |
| *Your location is unknown.* | Allow location access in System Settings → Privacy & Security → Location Services, or wait until the Mac has a location. |
| *The APRS message was not accepted for transmission.* | Wait until PTT or the scan has ended, tune inside the ham band, and use a callsign of at most six characters plus SSID. |
| *This file is not a RepeaterBook CSV export.* | Download the CSV export (not the web page) from RepeaterBook. |
| *This file is not a DARC repeater list.* | Download the CSV export (not the web page) from the DARC repeater lists, or use **Import from RepeaterBook** for a RepeaterBook file. |
| *The radio did not start its bootloader.* | Check the USB cable (it must carry data) and close other apps that use the port, then update again. |
| *The radio stopped answering during the update.* / *The firmware could not be verified.* | Start the update again; it can always be repeated. |
| *The audio output cannot be started.* | Check the output device in System Settings → Sound, then connect again. The radio works without audio. |
| 📱 *The audio was interrupted. Connect again to listen.* | Another app took the audio and iOS did not hand it back. Connect again. |

See also the [Apple FAQ](faq.md) and the general [FAQ](../../FAQ.md).
