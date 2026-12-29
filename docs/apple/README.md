# Pocket Ham: kv4p HT for Apple platforms

Native SwiftUI app for **macOS (Apple Silicon)** first, then **iOS and iPadOS**,
talking to the kv4p HT over Bluetooth LE (all platforms) and USB (macOS).
Developed by DB3AC; App Store name *Pocket Ham for kv4p HT* ([ADR-0081](adr/0081-app-name-pocket-ham.md)).
No changes to the firmware or the Android app are required.

**Status:** the [roadmap](04-roadmap.md) shows which milestones are done.

**Website:** built from [site/](site/) and published with GitHub Pages of the repository that builds it, at
`https://<owner>.github.io/<repository>/`; `tools/repository-url.sh pages` prints the address
([ADR-0067](adr/0067-website.md), [ADR-0089](adr/0089-links-follow-the-building-repository.md)).

## Documents

| Document | Purpose |
|---|---|
| [01-feasibility.md](01-feasibility.md) | Existing system, feature inventory, platform constraints, risks |
| [02-architecture.md](02-architecture.md) | Packages, layers, abstractions, Android → Apple mapping |
| [03-protocol-spec.md](03-protocol-spec.md) | BLE GATT, KISS framing, vendor commands, structures, flow control |
| [04-roadmap.md](04-roadmap.md) | Phases, milestones, acceptance criteria |
| [05-testing-strategy.md](05-testing-strategy.md) | TDD, 100 % coverage, golden vectors, simulator, CI |
| [hardware-tests.md](hardware-tests.md) | Hardware tests with IDs and their status |
| [adr/](adr/README.md) | Architecture Decision Records |
| [manual.md](manual.md) | User manual |
| [faq.md](faq.md) | Apple FAQ |
| [release.md](release.md) | App Store release: screenshots, store texts, website, steps |
| [app-store-listing.md](app-store-listing.md) | The texts of the App Store product page |

## Key decisions at a glance

- Native Swift 6 / SwiftUI multiplatform, no Catalyst ([ADR-0003](adr/0003-app-technology.md), [ADR-0012](adr/0012-platform-strategy.md))
- BLE everywhere, USB serial on macOS ([ADR-0002](adr/0002-radio-transport.md))
- Android code reused unmodified as test oracle ([ADR-0004](adr/0004-android-code-reuse.md))
- Minimum OS 26 ([ADR-0008](adr/0008-minimum-os-versions.md))
- Firmware flashing over USB on macOS; external on iOS/iPadOS ([ADR-0009](adr/0009-firmware-updates.md)), with one bundled firmware ([ADR-0084](adr/0084-one-bundled-firmware.md))
- 100 % coverage with minimal adapter exclusions ([ADR-0011](adr/0011-coverage-policy.md))
- GitHub Actions PR gate ([ADR-0013](adr/0013-ci-pr-gate.md))
- In-process + BLE peripheral simulator with scenarios ([ADR-0014](adr/0014-radio-simulator.md))

Contribution rules: [`CLAUDE.md`](../../CLAUDE.md).
