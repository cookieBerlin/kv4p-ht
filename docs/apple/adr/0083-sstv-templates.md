# ADR-0083: SSTV templates and series

- **Status:** Proposed
- **Date:** 2026-12-14
- **Extends:** [ADR-0063](0063-sstv.md), [ADR-0052](0052-memory-sync.md)

## Context

Sending SSTV is planned rather than spontaneous: the images and texts are made at home, often on the Mac, and at the
site, with the antenna in one hand, only choosing and sending should be left. The send sheet of
[ADR-0063](0063-sstv.md) starts from nothing each time, with the callsign at the top, one line at the bottom and the
middle of the photo.

## Considered options

1. **Prepared images:** the finished picture is kept. Simple, but a report or the time cannot be changed any more.
2. **Templates with fields to fill in before sending:** a form of its own for what changes at the site, beside the
   editor that can change everything anyway.
3. **Templates that stay editable,** with placeholders for what the app knows by itself.

For the place of the texts: fixed positions, or free ones. A later change from the first to the second would change
a format that is already on several devices.

## Decision

Option 3, with free positions.

- **A template** has a name, a mode, an image and a layout: the section of the image (zoom and centre) and any
  number of lines of text, each with its place, size, colour and outline. It holds no frequency: the radio's stays, so
  that no template retunes it.
- **The places are fractions of the image,** so that a layout fits every mode. A text is kept inside the image: one
  at the very left starts at the left margin, however long it is, and one too wide is made smaller.
- **Placeholders** in a text become what they stand for as the image goes out: `{call}`, `{date}`, `{time}` (UTC),
  `{freq}` and `{locator}` (six characters, about 5 km). What is not known then is left out, and the editor says so.
- **One editor** for an image sent at once and for a template. **Send** sends what it shows and changes no template;
  **Save** keeps it. So a report for one station does not stay in the template.
- **The image is a copy,** at most 1280 pixels, as JPEG. It needs neither the photo library nor the internet later.
- **Storage and sync:** an entity of its own in the store of the memories, as two stores on one CloudKit database are
  asking for trouble. It follows the switch *iCloud sync* and the rules of ADR-0052. Layout and series are one JSON
  field each record, so that they can grow without a change of CloudKit's schema; the image is a separate field kept as
  an asset. A record this version cannot read, from a newer one, is not shown and not touched. The last change of a
  template wins as a whole.
- **A series** is a kind of template: an order of other templates by reference, so that a change of one applies in the
  series too, with a pause and a number of rounds.
  - It always ends: 1 to 20 rounds. The pause is at least 30 s, for the radio module to cool down.
  - After the pause it waits until the frequency is free, and gives up after 5 minutes.
  - **Stop**, a change of the connection, or an image that does not go out ends it, and the page says why.
- **The received image in a reply:** a layout can hold a frame for a received image. **Send Back…** puts the image into
  the frame of the template the user chooses.

## Consequences

- The CloudKit schema must be deployed to production again before a TestFlight or App Store build can sync templates.
- The sheet of 6.2b, with its switch for the callsign and its one line of text, is replaced by the editor. The
  callsign is an ordinary text now, there at first, and the editor warns if an image to transmit has none.
- The permission text for the location names SSTV images.
- A sync of the memories and one of the templates cannot be told apart, so the settings show one time for both.
