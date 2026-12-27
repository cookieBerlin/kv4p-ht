# ADR-0088: No automatic APRS transmissions on repeater channels

- **Status:** Accepted
- **Date:** 2026-12-27

## Context

An operator reported APRS packets on the frequency of a voice repeater. Beacons have a
frequency of their own since [ADR-0085](0085-vfos-and-home-screen-controls.md), but both
apps still acknowledged messages and repeated packets on whatever channel was tuned. On a
repeater channel these keyed the repeater and disturbed conversations, without the user
having done anything.

## Decision

- **A repeater channel** is a tuned channel whose transmit and receive frequencies differ.
  A simplex channel with an access tone is none.
- **While a repeater channel is tuned, both apps transmit neither automatic
  acknowledgements nor digipeated packets.** There is no setting for it.
- **They are dropped, not kept for later.** The sender repeats an unacknowledged message,
  so it is acknowledged once a simplex channel is tuned. An acknowledgement that is already
  waiting is dropped when a repeater channel is tuned before it is sent.
- **What the user starts still goes out:** messages and their retries. So do beacons on their own
  frequency; *Current frequency* keeps its warning.
- Received packets are shown, stored and notified as before.
- **The user is told:** the APRS indicator's text and the digipeating setting say that
  automatic replies pause on repeater channels.
- The APRS engines and their golden vectors stay unchanged; the apps decide before
  handing a frame to the radio.

## Consequences

- On a repeater channel, a sender sees a message as not delivered although it was received.
- A digipeater does nothing while its user listens to a repeater.
- A repeater entered as two equal frequencies is not recognised.
