# ADR-0081: The app is called Pocket Ham

- **Status:** Proposed
- **Date:** 2026-12-07
- **Amends:** rule 6 of [CLAUDE.md](../../../CLAUDE.md) (the developer's real name), [ADR-0067](0067-website.md) (the name of the website)

## Context

The Apple app was called *kv4p HT*, like the radio and the Android app, and *kv4p HT (by DB3AC)* in the App Store.
When the port was announced in the Discord of the kv4p HT project, its author welcomed it, but asked not to name it
*kv4p HT*: it is not an app of the project. Saying prominently that it is *for the kv4p HT* is welcome.

The app is meant to grow beyond voice and APRS, for example with SSTV, so the name should not tie it to one mode.

## Considered options

1. **Keep the name with a suffix**, such as *kv4p HT (by DB3AC)*: still the project's name.
2. **A name with a place**, after the workshop where the radios were built: means little to others.
3. **A radio word such as *Pocket HT* or *Talkie*:** names the device, not the hobby.
4. **Pocket Ham:** the ham radio station in the pocket; short enough for the home screen.

## Decision

Option 4.

- **Home screen, window titles, menus, About and permission texts:** *Pocket Ham*.
- **App Store:** *Pocket Ham for kv4p HT*, subtitle *Voice and APRS on 2 m / 70 cm*.
- **Text:** *kv4p HT* stays wherever it means the radio, its firmware or the original project.
- **Icon:** the radio of the project's artwork without its *kv4p* lettering, rendered by `make icon`; the artwork
  itself stays unchanged.
- **Unchanged:** the bundle identifier (the App Store Connect record hangs on it), the Xcode target and scheme,
  `KV4PHT.app`, the Swift packages, the repository and the website address. Users do not see them, and the website
  address is already linked from TestFlight and the announcement.
- **Developer:** *DB3AC Angelo Cuccato*, in About, on the website and in the copyright line. This is a decision of the
  developer and an exception to rule 6 of [CLAUDE.md](../../../CLAUDE.md) for these three places only.

## Consequences

- The App Store name was changed in App Store Connect by the developer; the next TestFlight build shows the new name.
- The screenshots show the old title until they are taken again for the release ([ADR-0076](0076-screenshots.md)).
- Earlier ADRs keep the old name: they record what was decided at the time.
