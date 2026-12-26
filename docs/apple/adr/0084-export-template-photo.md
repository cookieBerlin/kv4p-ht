# ADR-0084: Export the photo of an SSTV template

- **Status:** Proposed
- **Date:** 2026-12-15
- **Extends:** [ADR-0083](0083-sstv-templates.md), [ADR-0022](0022-memories-and-scan.md)

## Context

A template keeps its own copy of the photo ([ADR-0083](0083-sstv-templates.md)), so that it needs neither the photo
library nor the file it came from. If that file is lost, the template is the only copy left, and the user wants it
back. The app keeps the photo as a JPEG of at most 1280 pixels on its longest side, not the original.

On the Mac, the app may so far only read files the user chooses (user-selected read-only entitlement,
[ADR-0022](0022-memories-and-scan.md)), for the CSV import and the photo file of a template.

## Decision

- The menu of an image template, by right-click on the Mac and by holding it on iPhone and iPad, offers the photo:
  **Export Photo…** on the Mac saves it where the user chooses, **Share Photo…** on iPhone and iPad opens the share
  sheet, which also saves to Photos or Files.
- What goes out is the stored JPEG unchanged: without the texts, not compressed again, at the size the app keeps. The
  file is named after the template.
- A series has no photo of its own and offers none.
- On the Mac, the entitlement becomes **user-selected read-write**: the app writes only where the user chose in the
  save panel.

## Consequences

- A lost photo can be had back from the template, though at most at 1280 pixels; the original resolution is not kept.
- The Mac app can write the files the user picks in a save panel, and nothing else beyond its container.
