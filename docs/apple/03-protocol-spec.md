# 03 — Host ↔ Device Protocol Specification

Status: draft · Derived from the firmware and Android sources with firmware version 19; the differences of 17
are noted.

This document describes the protocol as implemented. The **source of truth is
the code**: `microcontroller-src/kv4p_ht_esp32_wroom_32/protocol.h` (firmware) and
`android-src/KV4PHT/app/src/main/java/com/vagell/kv4pht/radio/Protocol.java`
(Android). If this document and the code disagree, the code wins and this
document must be fixed. Golden test vectors (see
[05-testing-strategy.md](05-testing-strategy.md)) pin the byte-level behaviour.

Swift implementation: `apple-src/Packages/KV4PProtocol` (`RadioState`,
`DeviceState`, `FirmwareVersion`, `Hello`, `WindowUpdate`, `TXChannel`,
`FrameEncoder`, `KISSParser`, `SMeter`, `FlowControlWindow`; device side:
`HostFrameParser`, `DeviceFrameEncoder`). The device behaviour of §9 is
reproduced by `apple-src/Packages/KV4PSimulator`. Transports (§1):
`apple-src/Packages/KV4PTransport` (`BLELink`, `BLETransport`,
`SerialTransport`); GATT UUIDs: `BLEGATT`. Session lifecycle (§7):
`apple-src/Packages/KV4PRadio` (`RadioController`, `DesiredStateController`,
pinned to the Android `RadioModuleController` by `desired-state.json`).

All multi-byte values are **little-endian**. Floats are IEEE 754 binary32.
Structs are packed (no padding).

## 1. Transports

The same byte stream is carried over every transport. Each transport is an
independent session in the firmware with its own flags and flow-control window.

| Transport | Platforms (Apple) | Notes |
|---|---|---|
| BLE GATT | macOS, iOS, iPadOS | primary transport |
| USB serial | macOS | 115200 8N1 (the ESP32 USB-UART bridge) |
| Bluetooth Classic SPP | macOS (optional) | not planned for phase 1 |

### 1.1 BLE GATT

| Item | Value |
|---|---|
| Service UUID | `00000001-ba2a-46c9-ae49-01b0961f68bb` |
| TX characteristic (host → device) | `00000002-ba2a-46c9-ae49-01b0961f68bb`, Write + Write Without Response |
| RX characteristic (device → host) | `00000003-ba2a-46c9-ae49-01b0961f68bb`, Read + Notify |
| CCCD | `00002902-0000-1000-8000-00805f9b34fb` |
| Advertised name | `kv4p-vhf-XXXXXX` / `kv4p-uhf-XXXXXX` (24 bits of the eFuse MAC, hex); 17: `kv4p-XXXXXX` |
| Preferred ATT MTU | 517; 17: 247 (payload per write/notify = MTU − 3) |
| Flow-control window | 4096 bytes |

Connection sequence:

1. Scan for the service UUID.
2. Connect, discover the service and both characteristics.
3. Negotiate MTU (CoreBluetooth negotiates automatically; read
   `maximumWriteValueLength(for:)`).
4. Enable notifications on the RX characteristic. **The device only treats the
   session as connected and sends `HELLO` after the notify subscription.**
5. Bytes are a continuous KISS stream: a KISS frame may span several
   notifications/writes, and one notification may contain several frames.
   Writes are chunked to the ATT payload size; Write Without Response is
   preferred when available.

Firmware 19 switches BLE off (stops advertising and disconnects clients, until the next power cycle) once a
complete KISS frame arrives over USB.

## 2. KISS framing

| Symbol | Value |
|---|---|
| `FEND` | `0xC0` |
| `FESC` | `0xDB` |
| `TFEND` | `0xDC` |
| `TFESC` | `0xDD` |

Frame: `FEND <command byte> <escaped payload> FEND`.
Inside the frame `0xC0` → `DB DC`, `0xDB` → `DB DD`.

The command byte is `port << 4 | command`. Only **port 0** is used; frames for
other ports are ignored.

| KISS command | Value | Direction | Payload |
|---|---|---|---|
| DATA | `0x00` | both | AX.25 frame without FCS, 1…328 bytes |
| TXDELAY | `0x01` | host → device | 1 byte, units of 10 ms |
| PERSIST | `0x02` | host → device | 1 byte, CSMA persistence |
| SLOTTIME | `0x03` | host → device | 1 byte, units of 10 ms |
| SETHARDWARE | `0x06` | both | KV4P vendor frame (§3) |

Parser rules (identical in firmware and Android):

- Bytes before the first `FEND` are ignored.
- Consecutive `FEND`s delimit empty frames, which are ignored.
- An unknown escape sequence drops the frame until the next `FEND`.
- A decoded frame longer than `KISS_MAX_FRAME_SIZE` (= 2048 + 1 + 6) is dropped.
- DATA payloads longer than `AX25_MAX_KISS_DATA_LEN` (= 10·7 + 2 + 256 = 328) are dropped.

## 3. KV4P vendor frames

Carried in KISS SETHARDWARE:

```
FEND 0x06 'K' 'V' '4' 'P' 0x01 <kv4pCommand> <payload ≤ 2048 bytes> FEND
```

`0x01` is the KV4P protocol version. Frames with another prefix or version are
ignored. Payloads are capped at `PROTO_MTU = 2048` bytes.

### 3.1 Host → device commands

| Command | Value | Payload |
|---|---|---|
| `HOST_TX_AUDIO` | `0x0C` | IMA ADPCM blocks (§5); 19 rejects a length that is not a multiple of 128 |
| `HOST_DESIRED_STATE` | `0x0D` | `HostDesiredState` (22 bytes, §4.1) |
| `HOST_TX_DIGITAL` | `0x0E` | one 7-byte Codec2 1300 frame |
| `HOST_TX_AX25` | `0x0F` | `float freqTx`, `uint8 bw`, `uint8 ctcssTx`, AX.25 bytes (≤ 328) — transmit once on a temporary frequency, then restore RX config |

### 3.2 Device → host commands

| Command | Value | Payload |
|---|---|---|
| `DEBUG_INFO` | `0x01` | UTF-8 text |
| `DEBUG_ERROR` | `0x02` | UTF-8 text |
| `DEBUG_WARN` | `0x03` | UTF-8 text |
| `DEBUG_DEBUG` | `0x04` | UTF-8 text |
| `DEBUG_TRACE` | `0x05` | UTF-8 text |
| `HELLO` | `0x06` | `Hello` (§4.3) |
| `WINDOW_UPDATE` | `0x09` | `uint32 size` (§6) |
| `DEVICE_STATE` | `0x0B` | `DeviceState` (26 bytes, §4.2) |
| `RX_AUDIO` | `0x0C` | one IMA ADPCM block (§5) |
| `RX_DIGITAL` | `0x0E` | one 7-byte Codec2 1300 frame |
| `DEBUG_CRASHDUMP` | `0x11` | 19: UTF-8 text under 384 bytes, after `HELLO` if the last reset was a panic or watchdog |

Unknown commands are ignored by the host.

## 4. Structures

### 4.1 `HostDesiredState` (22 bytes)

| Offset | Type | Field |
|---|---|---|
| 0 | uint32 | `sequence` — incremented by the host for each new desired state |
| 4 | int32 | `memoryId` |
| 8 | uint16 | `flags` (§4.4) |
| 10 | uint8 | `bw` — `0x00` = 12.5 kHz, `0x01` = 25 kHz |
| 11 | float | `freqTx` (MHz) |
| 15 | float | `freqRx` (MHz) |
| 19 | uint8 | `ctcssTx` — SA818 tone index, 0 = none |
| 20 | uint8 | `squelch` — 0…8 |
| 21 | uint8 | `ctcssRx` — SA818 tone index, 0 = none |

Tone index `n` (1…38) is the `n`-th of 67, 71.9, 74.4, … 250.3 Hz, as in the
Android `ToneHelper` (`CTCSS` in `KV4PProtocol`, pinned by `ctcss.json`).

### 4.2 `DeviceState` (26 bytes)

Bytes 0–21 have the same layout as `HostDesiredState` (`sequence` is
`appliedSequence`), followed by:

| Offset | Type | Field |
|---|---|---|
| 22 | char | `radioModuleStatus` — `'f'` found, `'x'` not found, `'u'` unknown |
| 23 | uint8 | `mode` — 0 TX, 1 RX, 2 stopped |
| 24 | uint8 | `lastError` — 0 none, 1 radio config failed, 2 filters failed |
| 25 | uint8 | `latestRssi` — raw SA818 RSSI |

S-meter: `dBm = rssi · 1.2 − 160.8`; S1 = −141 dBm, S9 = −93 dBm, 6 dB per S unit,
then 20 dB steps up to bar 12, above −30 dBm = overload (13). Reference:
`Protocol.calculateSMeterValue`.

### 4.3 `Hello` = `Version` (17) + `DeviceState` (26) + name

After the 43 fixed bytes, firmware 19 sends a `uint8` length (1…24) and the device name in UTF-8 without a
terminator. Firmware 17 sends only the 43 bytes. The app accepts both; a version of 19 or later without a
name, and a length that does not match the payload, are rejected. Android accepts only the named form.

`Version`:

| Offset | Type | Field |
|---|---|---|
| 0 | uint16 | `ver` — firmware version (currently 19) |
| 2 | char | `radioModuleStatus` |
| 3 | uint32 | `windowSize` — initial flow-control window of this session |
| 7 | uint8 | `rfModuleType` — 0 SA818 VHF, 1 SA818 UHF |
| 8 | float | `minRadioFreq` (MHz) |
| 12 | float | `maxRadioFreq` (MHz) |
| 16 | uint8 | `features` (bitmask below) |

| Feature bit | Meaning |
|---|---|
| `1 << 0` | `HAS_HL` — high/low power switch |
| `1 << 1` | `HAS_PHY_PTT` — physical PTT button |
| `1 << 2` | `HAS_ESP32_AFSK` — AFSK modem in firmware |
| `1 << 3` | `HAS_FREEDV_2400B` — FreeDV 2400B modem in firmware |
| `1 << 5` | `HAS_NVS_STATUS` — 19: the firmware tells whether its board configuration is there |
| `1 << 6` | `NVS_MISSING` — 19: the board configuration (NVS) is missing |

The Android app requires `ver` 19. The Apple app requires 17 with `HAS_FREEDV_2400B`, and recommends 19
([ADR-0084](adr/0084-one-bundled-firmware.md)).

### 4.4 State flags (`uint16`)

| Bit | Name | Host | Device | Scope |
|---|---|---|---|---|
| 0 | `RADIO_CONFIG_VALID` | ✓ | ✓ | global |
| 1 | `PTT_REQUESTED` | ✓ | ✓ | global |
| 2 | `RX_AUDIO_OPEN` | ✓ | ✓ | session |
| 3 | `HIGH_POWER` | ✓ | ✓ | global |
| 4 | `RSSI_ENABLED` | ✓ | ✓ | global |
| 5 | `FILTER_PRE` | ✓ | ✓ | global |
| 6 | `FILTER_HIGH` | ✓ | ✓ | global |
| 7 | `FILTER_LOW` | ✓ | ✓ | global |
| 8 | `PHYS_PTT_DOWN` — button 1; 17: either button | | ✓ | device only |
| 9 | `TX_ACTIVE` | | ✓ | device only |
| 10 | `SQUELCHED` | | ✓ | device only |
| 11 | `TX_ALLOWED` | ✓ | ✓ | global |
| 12 | `ENABLE_STATUS_REPORTS` | ✓ | ✓ | session |
| 13 | `FREEDV_2400B` | ✓ | | global |
| 14 | `PHYS_PTT2_DOWN` — 19: button 2 | | ✓ | device only |
| 15 | `SQ_OPEN_OVERRIDE` — 19: keeps the squelch open while any session sets it | ✓ | ✓ | session |

*Session* flags apply only to the sending session (e.g. RX audio is streamed only
to sessions with `RX_AUDIO_OPEN`). *Global* flags change the radio for all
sessions. With `ENABLE_STATUS_REPORTS`, the device sends `DEVICE_STATE`
periodically (every 500 ms) and on changes.

## 5. Audio

| Item | Value |
|---|---|
| Sample rate on the wire | 16 000 Hz, mono, 16-bit PCM before encoding |
| Codec | IMA ADPCM, WAV block layout (4-byte header + 4-bit nibbles) |
| Block | 128 bytes = 249 samples ≈ 15.56 ms |
| Firmware internal rate | 48 kHz (resampling ×3 on the device) |
| TX watchdog | device stops TX if no audio arrives for 100 blocks (≈ 1556 ms); 17: 50 blocks |

In FreeDV 2400B mode the device sends `RX_DIGITAL` instead of `RX_AUDIO`, and the
host sends `HOST_TX_DIGITAL` Codec2 1300 frames (7 bytes each).

Over BLE, one `HOST_TX_AUDIO` frame can carry several blocks of microphone audio (firmware 19):
`max(1, min(3, payload / 150))`, with the ATT payload of the connection. A partial batch is discarded when
PTT ends. TX voice waits at most 100 ms for room in the window and is then dropped.

Reference implementation: `ImaAdpcm.java`.

## 6. Flow control (host → device)

- On `HELLO`, the host sets its send window to `Version.windowSize`.
- Before writing a frame, the host waits until the window ≥ the **encoded** frame
  length (including `FEND`s and escapes), then subtracts that length.
- After processing each received frame, the device sends `WINDOW_UPDATE` with the
  encoded length it consumed (opening and closing `FEND` included); the host adds
  it to the window.
- Frames the device ignores (other KISS port, unknown command, wrong length) are
  acknowledged too. **Empty and dropped frames (unknown escape, oversize) are not
  acknowledged**: their credit is lost until the next `HELLO`.
- Device → host traffic has no application-level flow control.

## 7. Session lifecycle

1. Transport connects (BLE: after notify subscription).
2. Device sends `HELLO` (version + current device state).
3. Host checks the version, initialises the window, then sends
   `HOST_DESIRED_STATE` with the session flags it needs (`RX_AUDIO_OPEN`,
   `ENABLE_STATUS_REPORTS`) and the radio configuration.
4. Device applies the state and reports `DEVICE_STATE` with `appliedSequence`
   equal to the host's `sequence` once applied.
5. TX: host sets `PTT_REQUESTED` (and `TX_ALLOWED`), streams `HOST_TX_AUDIO`,
   then clears `PTT_REQUESTED`.
6. On disconnect the device clears the session flags.

## 8. Open points

- Exact semantics of `memoryId` on the device side.
- Behaviour when several sessions request conflicting global flags.
- **Two firmware builds report version 17**: the released image has no BLE GATT service; the nightly build
  has it. The only visible difference in `HELLO` is `FEATURE_HAS_FREEDV_2400B` (set by the nightly build).

## 9. Firmware behaviour (firmware 19 and 17)

The nightly build of 17 reports the same version as the released firmware 17, which differs: Opus voice on
`0x07`, no `0x0C`–`0x0F`, no BLE and no FreeDV ([ADR-0084](adr/0084-one-bundled-firmware.md)).

Observed in `kv4p_ht_esp32_wroom_32.ino` and `txAudio.h`; the simulator
reproduces it and its tests pin it.

| Topic | Behaviour |
|---|---|
| Sequence | Session flags of a `HOST_DESIRED_STATE` always apply; the global part only if its `sequence` is greater than the applied one (19; while a group configuration is pending, greater than the desired one) or the device's (17). 19 reports a sequence as applied only once the radio module applied it, so a failed configuration (`lastError` 1) can be sent again. Hosts sync from `DeviceState.appliedSequence` before their next update. |
| Reported flags | `DeviceState.flags` = global desired flags ∪ the session's flags ∪ `PHYS_PTT_DOWN`, `TX_ACTIVE`, `SQUELCHED`. Radio fields are the applied configuration. |
| Status reports | With `ENABLE_STATUS_REPORTS`: on every change (in the main loop after the frame's `WINDOW_UPDATE`) and every 500 ms. |
| TX | Only with `PTT_REQUESTED` and `TX_ALLOWED`. KISS DATA is transmitted only with `TX_ALLOWED`; `HOST_TX_AX25` only needs a frequency within the module range. |
| TX watchdog | After 1556 ms (17: 778 ms) without `HOST_TX_AUDIO` the device clears `PTT_REQUESTED` and increments the sequence. |
| Runaway TX | TX stops after more than 200 s, even with audio. |
| Disconnect | Clears the session flags; a requested PTT stays until the watchdog fires. A reconnect sends `HELLO` again. |
| Boot | The stored configuration is loaded with `sequence` 0, PTT and session flags cleared; out-of-range frequencies are clamped (memory id −1). New device: 144 MHz (VHF) / 435 MHz (UHF), 25 kHz, high power, RSSI on. |
| SA818 missing | 19: no stall; `lastError` reports the failure and PTT does not transmit. 17: the firmware retries SA818 commands forever: the first `HOST_DESIRED_STATE` that needs one (always the first after boot without module) stalls the device. Hosts must not send radio configuration when `radioModuleStatus` is not found. |
