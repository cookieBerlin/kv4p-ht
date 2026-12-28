# Firmware: proposals for the original project

Findings about the ESP32 firmware from work on the Android and Apple apps and from an
operator's feedback. This fork keeps the firmware identical to
[VanceVagell/kv4p-ht](https://github.com/VanceVagell/kv4p-ht), so nothing here is
changed in the fork. The list is the basis for a separate branch with issues or pull requests there.

- **Checked against:** firmware 19, upstream commit `a4761fd8`. Paths are relative to
  `microcontroller-src/kv4p_ht_esp32_wroom_32/`; line numbers refer to that commit.
- **Evidence:** *Code* = follows from reading the code. *Report* = observed by an operator,
  cause not proven. Nothing was reproduced on hardware yet.

| # | Topic | Kind | Evidence | Priority |
|---|---|---|---|---|
| [1](#1-a-waiting-off-channel-packet-blocks-ptt-and-reception) | A waiting off-channel packet blocks PTT and reception, without a time limit | Bug | Code | High |
| [2](#2-host_tx_ax25-ignores-tx_allowed) | `HOST_TX_AX25` ignores `TX_ALLOWED` | Bug or decision | Code | High |
| [3](#3-the-host-cannot-cancel-queued-packets) | The host cannot cancel queued packets | Feature | Code | High |
| [4](#4-the-host-does-not-learn-what-became-of-a-packet) | The host does not learn what became of a packet | Feature | Code | Medium |
| [5](#5-regular-pop-in-the-speaker) | Regular pop in the speaker | Bug | Report | High, measure first |
| [6](#6-low-s-meter-or-low-sensitivity) | Low S-meter or low sensitivity | Question | Report | Medium, measure first |

## 1. A waiting off-channel packet blocks PTT and reception

**Where:** `prepareAx25TxOverrideChannel`, `ax25TxLoop`, `radioLoop`, `reconcileDesiredState`
in `kv4p_ht_esp32_wroom_32.ino` (546, 570, 445, 230); `Ax25TxScheduler::ready` in `ax25TxScheduler.h`.

**What happens:** for a packet with a frequency override, such as a beacon on 144.800 MHz
while the user listens to a repeater, the firmware tunes the module to the packet's
channel and then waits until that channel is clear. The wait has no limit. Meanwhile:

- `radioConfigApplied` is false, so `radioConfigReady()` is false and a requested PTT is
  not keyed.
- `radioLoop` does not restore the user's channel while `ax25OverrideChannelPrepared` is
  set, so the user hears the packet's channel instead of their own.

On a busy APRS channel, the radio can miss a call and refuse PTT for an unknown time.

**Proposal:** limit the time on the packet's channel, for example to 2 to 5 s; then go back
to the user's channel and try again later or drop the packet (see 4). A PTT request should
win at once: restore the user's channel, key, and send the packet afterwards.

**Done when:** a native test with a permanently busy channel shows that PTT keys within a
fixed time and the user's channel comes back.

## 2. `HOST_TX_AX25` ignores `TX_ALLOWED`

**Where:** `handleCommands`, case `COMMAND_HOST_TX_AX25` (518);
`Ax25TxScheduler::dropDisallowedStandardJobs`.

**What happens:** voice and plain KISS DATA are sent only with `HOST_STATE_TX_ALLOWED`.
A packet with a frequency override needs only a frequency within the module's range. It is
neither refused nor dropped when `TX_ALLOWED` goes off.

**Why it is not a plain bug:** hosts derive `TX_ALLOWED` from the *tuned* channel. The
flag can be off because the user listens outside the ham band while a beacon on the APRS
channel is legal. Simply checking the flag would break that.

**Proposal:** a separate global flag, such as *transmitting forbidden* (listen-only), that
blocks every way to transmit and drops all queued packets. Alternatively, document that the
host alone is responsible for `HOST_TX_AX25`.

**Done when:** with the flag set, nothing is transmitted by voice, KISS DATA or
`HOST_TX_AX25`, and queued packets are gone.

## 3. The host cannot cancel queued packets

**Where:** `Ax25TxScheduler` (queue of two), `handleCommands`.

**What happens:** once handed over, a packet with an override stays in the queue until it is
sent or tuning fails. If the user switches to listen-only, switches beacons off or closes the
app, the packet can still go out as soon as the channel is clear. Only a restart of the
ESP32 removes it.

**Proposal:** a vendor command that empties the queue and restores the user's channel. Also
consider a maximum age for packets, and emptying the queue when the session that sent
them ends.

**Done when:** after the command, no queued packet is transmitted, and the user's channel is
applied again.

## 4. The host does not learn what became of a packet

**Where:** `handleCommands` (524), `handleAx25Data` (534), `ax25TxLoop`.

**What happens:** if the queue is full, the packet is dropped with a log line only. The host sees
neither that nor the moment a packet was sent; it can only guess from `TX_ACTIVE`. The apps
therefore cannot show reliably whether a beacon or message went out.

**Proposal:** an optional report per packet, with a number chosen by the host and a result: sent,
dropped because the queue was full, expired, cancelled or tuning failed. It needs a feature bit so
that older hosts are not affected.

**Done when:** each accepted `HOST_TX_AX25` leads to exactly one result.

## 5. Regular pop in the speaker

**Report:** an operator hears a regular popping noise in the speaker. The board version, the
firmware version and the interval are not known yet.

**Suspects, none proven:**

- `rssiLoop` (642) asks the SA818 for `RSSI?` every 100 ms while receiving. The Android app's
  source notes crosstalk between the serial line and the audio trace on v1.x boards and refers to
  [issue 310](https://github.com/VanceVagell/kv4p-ht/issues/310). Ten times per second would rather
  sound like a buzz than like single pops.
- Retuning to the APRS channel and back for each beacon, see 1.

**Measure first:** note board, firmware and interval. Then compare: RSSI reporting off
(`HOST_STATE_RSSI_ENABLED`), beacons off, squelch closed and open, and USB versus Bluetooth.
Record the audio, if possible.

**Proposal if RSSI is the cause:** ask less often, for example every 500 ms, and not while the squelch is
open or a packet is being received; or make the interval a host setting.

## 6. Low S-meter or low sensitivity

**Report:** the S-meter reads low; the receiver may be insensitive.

**Known:** the firmware passes the SA818's RSSI value on unchanged. The apps convert it with
`dBm = RSSI × 1.2 − 160.8` and S9 at −93 dBm. Whether that formula fits all modules, VHF and
UHF alike, is not documented.

**Measure first:** feed known levels, for example −120, −107, −93 and −73 dBm at 145 and 435 MHz, note
the raw RSSI, and measure the sensitivity for 12 dB SINAD. Without a signal generator, compare with
another receiver on the same antenna.

**Proposal if the formula is off:** correct it in the apps if the error is the same for all modules, or
store a calibration offset in the board configuration (NVS) and report it in `HELLO`.

## Not a firmware topic

- **Wide FM broadcast reception:** the SA818 receives narrow FM in the 2 m or 70 cm range only.
- **Beacons on the tuned channel:** the choice of the frequency is made in the apps and is fixed there.
- **Bluetooth headsets:** the headset is connected to the phone, not to the radio.
