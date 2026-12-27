# ADR-0087: Map in the Android app

- **Status:** Proposed
- **Date:** 2026-12-27

## Context

[ADR-0082](0082-feature-parity-with-android.md) asks for the same features in both apps. The Apple app shows
memories and APRS stations on a map ([ADR-0068](0068-map.md)); Android has no built-in map, so the app needs a
library and a source of map tiles. Requirements: a free licence compatible with GPLv3, maintained, no API key or
account, no Google Play services, usable without a network, and the tile provider's rules kept. So far the app
contacts nobody unasked.

## Decision

### Engine

**MapLibre Native for Android** (`org.maplibre.gl:android-sdk-opengl`, BSD-2-Clause, 13.8.1). It is actively
released, needs no key and no Google Play services. The OpenGL artifact is used because the default one demands
Vulkan. Its licence text is shown under *Layers* > *About the map*.

Rejected: osmdroid (archived in November 2024), Google Maps (Play services, key, not free), a map drawn by the app
itself (pan, zoom, tiles and caching to write and maintain).

The native library is large. It is compressed in the APK (`useLegacyPackaging`), with all four ABIs kept: the debug
APK grows from 15.0 MB to about 30.6 MB (Lombok, needed only to compile, is no longer packed), and the installed app grows by more, as Android unpacks the library of the
device's processor.

The library's Wi-Fi state permission is removed, and its cache of tiles is kept out of backups.

### Tiles

The standard tiles of the OpenStreetMap Foundation, `https://tile.openstreetmap.org/{z}/{x}/{y}.png`, under its
[tile usage policy](https://operations.osmfoundation.org/policies/tiles/):

- "© OpenStreetMap contributors" stands on the map whenever tiles do, and opens the copyright page.
- Requests carry `kv4pHT/<version> (Android; com.vagell.kv4pht)`, nothing about the user or the device.
- The library's cache follows the servers' cache headers. Tiles of neighbouring zoom levels are not fetched ahead,
  and there is no bulk download or offline area.
- *Layers* has *Report a map error*.

**What the provider learns** is the device's IP address and the map area looked at, and so roughly where the user
is when the map is centred there. Memories, stations and the callsign are not sent. The app says this and asks
before the first tile is loaded. Without consent, or without a network, the markers stand on a plain background;
the choice can be changed under *Layers*.

The policy recommends that the tile address can be changed without an update; it cannot. The provider may withdraw
access at any time; the markers and the list keep working then.

### Behaviour

As in ADR-0068: the layers, bands, station time window, what a tap shows and offers, framing and *Show all*, the
page switched off under *Settings* > *Pages*, and the own position only while the page is shown, access is granted
and at most once a minute, asked for only by its button. The position comes from the provider the app already uses
for beacons.

Differences:

- Markers closer than 40 dp are drawn as one with their number; a tap zooms in, or names them to choose from when
  they are at one place.
- The background map is off until the user agrees.
- The list, by distance as on Apple, is also how TalkBack reaches memories and stations: the drawn map is not
  readable to it. A station's row has *Open chat* as an accessibility action.
- On a low screen the card of a tapped point stands beside the map.

What is on the map, clusters and framing are plain classes without the library, which stands behind one interface
(`MapEngine`), so tests run without it. Its drawing, gestures and requests can only be checked on a device.
