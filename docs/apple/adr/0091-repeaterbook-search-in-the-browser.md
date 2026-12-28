# ADR-0091: The Apple app searches RepeaterBook in the browser

- **Status:** Proposed
- **Date:** 2026-12-27

## Context

The Android app finds nearby repeaters itself: it asks RepeaterBook's Export API with a token of the user's
account, under the User-Agent `kv4pht`, and filters the answer (25 miles, FM analog, open, on air, the radio's
band). ADR-0082 asks for the same in the Apple app.

RepeaterBook's [API rules](https://www.repeaterbook.com/wiki/doku.php?id=api), read on 2026-12-27, say:

- Access needs approval. An approval does not cover forks or other redistributed clients.
- The User-Agent identifies the approved application and includes a working contact e-mail.
- A distributed app carries no token of its own; each user creates one for that approved application.
- Nearby repeater finders are generally not authorized without written permission.

Pocket Ham has no approval, and this repository holds no e-mail address (root `CLAUDE.md`, rule 6).
The website's search by radius is public. Its [terms](https://www.repeaterbook.com/about/legal) forbid automated
copying and ask for the credit *Data courtesy of RepeaterBook.com.* with a link. Its export needs a sign-in.

## Decision

- The app sends RepeaterBook no request of its own, uses no token and does not borrow the Android app's
  User-Agent.
- **Import from RepeaterBook** opens the website's search by radius in the user's browser, filled in with a city
  or grid square, or with the device's position rounded to a tenth of a degree; 25 miles, FM, on air, and the
  band of the connected radio, both without one.
- The user signs in there, exports the open repeaters as a CSV file and imports it as before
  ([ADR-0065](0065-darc-import-and-memory-kinds.md)).
- The screen shows the credit and the link.

## Consequences

- The apps differ: Android lists repeaters itself, Apple needs the browser and a file.
- Nothing is parsed from the network, so there are no responses, tokens or rate limits to handle.
- The address of the search page is not a documented interface; RepeaterBook may change it.
- Searching in the app needs RepeaterBook's written approval of Pocket Ham, including a contact address the
  maintainer chooses to publish. A later ADR would supersede this one.
