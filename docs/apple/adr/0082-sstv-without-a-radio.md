# ADR-0082: SSTV without a radio, by microphone and loudspeaker

- **Status:** Proposed
- **Date:** 2026-12-14
- **Extends:** [ADR-0063](0063-sstv.md)

## Context

SSTV is sound, so two devices can exchange images through the air of a room, and an app beside any receiver can
decode what its loudspeaker plays. [ADR-0063](0063-sstv.md) covers only the audio of the connected radio. Without
one, the page could neither receive nor send.

Until now, the microphone was only on while the user transmits. Listening changes that promise, so it has to be
the user's explicit choice each time.

## Considered options

1. **Only with a radio:** nothing to explain, but the page is empty without one.
2. **Microphone and loudspeaker also while connected:** a second decoder, or a choice between two sources, and audio
   that competes with the radio's.
3. **Microphone and loudspeaker only without a connection:** one decoder, one use of the audio at a time.

## Decision

Option 3.

- **Receiving:** **Listen with Microphone** on the SSTV page starts it, and nothing else does. It goes on on other
  pages and with the screen locked until **Stop Listening**, a connection to a radio, a call or switching off the
  page ends it; it does not start again by itself after these. The sound is decoded and not stored. Images go into
  the gallery as others do, without a frequency.
- **Sending:** without a connection, the button of the send sheet says **Play** instead of **Send**, and the image is
  played on the current output, which may also be headphones or a cable. The button fixes the way: if the
  connection changes before the image starts, nothing is sent or played, and an image on its way to the radio never
  continues aloud, nor the other way round.
- **Rules of transmitting do not apply to playing:** it needs no callsign, and listen-only mode and the frequency
  limits do not block it, as the app transmits nothing. Who holds the device to a radio is responsible for that.
- **Both at once:** playing pauses listening, as the app would receive its own image, and listening resumes after it.
- **Audio:** `SSTVAcoustics` owns the microphone, the output and the audio session while no radio is connected, and
  changes them one step after the other. An image to play is handed to the player whole, so that nothing that keeps
  the app busy makes a gap, which would shift the image. Lost headphones end playing, which would otherwise go on
  aloud. Listening has a microphone adapter of its own, so that PTT stays as it is; when the system changes the
  input device, it starts again with the new one.
- **Decoder:** the microphone delivers pieces of any length, but the decoder finds at most one sync pulse in each. So
  the receiver splits them into the size of the radio's audio blocks.

## Consequences

- The microphone's permission text, the privacy page, the FAQ and the notes for App Review name listening.
- The background mode `audio` now also covers listening, which the system shows with its microphone indicator.
- A microphone always delivers sound, and the decoder draws noise as lines. So an image that is cut off is drawn to
  its end, and the rule of 5 s without new lines in ADR-0063 does not apply. **Stop Listening** keeps the part
  received, **Discard** throws it away.
- Echo in a room smears the tones. In a simple model, moderate echo left the images good, and strong echo hid the VIS
  code in every mode, so that no image started. Real rooms and devices are a hardware test, HW-47; whether the
  audio session needs the mode `measurement`, without the system's processing of the microphone, is open until then.
