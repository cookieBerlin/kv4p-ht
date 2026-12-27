# ADR-0085: VFOs and home screen controls

- **Status:** Proposed
- **Date:** 2026-12-27

## Context

[ADR-0082](0082-feature-parity-with-android.md) asks for the same features in both apps. The home screen gets two
VFOs, up and down, lights for RX/TX and APRS and a squelch control, and beacons get a frequency of their own. The
behaviour is written down in [the parity plan](../parity-plan.md); this records the decisions for the Apple app.

## Decision

- **VFO A and B** are kept on each device, like the chosen radio and tuning ([ADR-0051](0051-settings-sync.md)):
  they describe what this radio is doing, not what the operator prefers. They are not synced. Only what the operator
  types or steps changes the active VFO, so that connecting a radio of the other band or the simulator leaves it.
  A VFO that stores nothing takes the frequency of a connected radio. While the radio is on another frequency than
  the active VFO stores, neither VFO shows as chosen.
- **One header** on iPhone, iPad and Mac, with no more lines than before: the VFO buttons with the memory name and
  the lights, the frequency with − and +, and the S-meter with the squelch. A line more left too little room on an
  iPhone on its side. In a wide window, the lights stand in the volume line, as the column is too narrow for them
  beside **Disconnect**. With the accessibility text sizes, these stand one below the other.
- **− and +** step the VFO by the raster, or go through the memories of the shown group
  ([ADR-0064](0064-frequency-input.md) keeps the digit steps). The Mac gets them too.
- **A squelch choice** in addition to the mark on the S-meter ([ADR-0050](0050-draggable-squelch-mark.md)): the drag
  stays, but it is hard to discover. It is a plain picker with its name, as for the memory group.
- **Lights** have a symbol and a word each, never the colour alone. The RX/TX light replaces the squelch symbol.
- **Beacon frequency:** VHF and UHF each have a choice of their own, stored and synced apart, as on Android. No choice
  means 144.800 MHz on VHF and no beacon on UHF. *Current frequency* is an explicit choice; earlier versions stored
  it as no frequency, so those settings no longer send on the tuned channel, and a one-time notice tells users who had
  the beacon on.
- **The single frequency of earlier versions** goes to the band it belongs to. Their synced value, which another
  device may still write, only fills a band without a choice while the cloud has none of the new ones; the app never
  writes it, so earlier versions cannot undo a choice and do not learn of new ones.
- **A packet waiting for a free channel** keeps the firmware from keying, without a time limit. While one may be
  waiting (a packet off the tuned channel, until the radio reported its transmission, at most 2 minutes), PTT and
  the access tone wait 10 s instead of 2 s and the app shows **WAIT**.

## Consequences

- The header is one line taller on a phone held upright.
- On a busy APRS channel, PTT can still give up; only the firmware can change that
  ([proposals](../../firmware-todo.md)).
- If the report of the packet's transmission is lost or the radio drops it, the next PTT waits longer for the radio
  than needed. Once the radio reports that it transmits for the PTT (with the PTT's state applied), it counts as on
  air.
