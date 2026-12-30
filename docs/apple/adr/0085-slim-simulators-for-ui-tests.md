# ADR-0085: Slim simulators for the UI tests

- **Status:** Accepted
- **Date:** 2026-12-26, accepted 2026-12-28 with the CI results
- **Amends:** [ADR-0062](0062-accessibility-audit.md) and [ADR-0072](0072-ui-tests-in-parallel.md) (the simulators of
  `make a11y`)

## Context

A freshly booted iOS simulator starts about 200 background services: Siri, Spotlight indexing, photo analysis,
widgets, wallpaper, iCloud sync. The UI tests need none of them, but they compete with the tests for CPU and memory.
On a busy machine a UI query then runs out of time, which is the main cause of the failed UI test jobs
([ADR-0072](0072-ui-tests-in-parallel.md)).

[SimSlim](https://github.com/MobAI-App/simslim) (MIT) turns these services off through launchd overrides inside the
simulator, through `xcrun simctl`; it changes neither the shared runtime nor the app. Its source runs only `xcrun
simctl`, `launchctl` inside the simulator and macOS tools such as `ps` and `footprint`, without network access or
`sudo`. On iOS 18.5 and later the change lasts across reboots.

Measured on a development Mac (macOS 27.2.1, iOS 27.2, `make a11y UI_TESTS=audit-pages` on a copy of the iPhone 18 Pro
simulator, build already done, 0 findings each):

| | Stock (2 runs) | Slim |
|---|---|---|
| Whole run | 436 s, 658 s | 234 s |
| Tests only | 325 s, 552 s | 188 s |
| Mean load of 1 minute, 8 cores | 102, 130 | 8 |
| Memory of the booted simulator | 7.62 GB, 204 processes | 2.58 GB, 76 processes |

The stock run after the slim one was the slowest, so the order of the runs does not explain the difference. The
memory of both is about four times what it would be, because of a macOS 27.2 bug with the dyld cache of iOS 27
runtimes, fixed in macOS 27.3 ([SimSlim issue #73](https://github.com/MobAI-App/simslim/issues/73)); the CI runner
has macOS 27.0.1 and is not affected, so it gains less memory there.

## Considered options

1. **Stock simulators** with the retries of ADR-0072: the query timeouts stay.
2. **Fewer or simpler UI queries:** done where it helped; the remaining load comes from the simulator, not the tests.
3. **SimSlim, as a pinned release:** downloaded once, checked against its SHA-256.
4. **SimSlim through Homebrew or `go install …@latest`:** an unpinned third-party binary on every run.

## Decision

Option 3, on this Mac and in every CI job of a simulator.

- **`make sim-slim`** turns off the services of the simulators of `A11Y_DEVICES`, the same as `make a11y` uses, from
  their next boot on; `SIM_SLIM=off` turns them on again. The device `Mac` is skipped. A booted simulator is refused,
  so that a running test is never rebooted; the simulators stay shut down
  (`scripts/sim-slim.sh`, `simslim on --no-boot` and `simslim off --preserve-boot-state`).
- **The release** is pinned by its version and SHA-256 in `scripts/sim-slim.sh` and kept under `.build/simslim`; a
  download that does not match is deleted and fails the target. A new release is read first, then pinned.
- **The full profile:** the UI tests run in the demo mode and need none of the services.
- **CI** runs `make sim-slim` before `make a11y` in each UI test job of a simulator, not in those of the Mac.
- **`make a11y` stays unchanged:** it runs on slim and on stock simulators alike. The simulator lookup by name is shared
  by both scripts (`scripts/simulators.sh`).

## CI results

The first CI run with slim simulators (pull request #120), against the jobs of the same device and selection in the
ten runs before, with stock simulators:

| Job | Slim | Stock |
|---|---|---|
| iPhone 18 Pro, audit-pages | 10 min | 16–29 min, mostly 16–19 |
| iPhone Duo, audit-pages | 8 min | 17–37 min, median 21 |
| iPhone Duo, functional | 15 min | 25–31 min, median 27 |
| iPhone Duo, audit-settings | 18 min | 23–39 min, median 25 |
| Mac, functional (not slim, control) | 6 min | 5–7 min |

All slim jobs passed. The Mac job kept its time, so the gain is not a faster runner. The other jobs of that run got no
macOS runner from GitHub and were cancelled without a result.

## Consequences

- UI test jobs of a simulator take about a third to a half less time on CI, and the runner is far less busy.
- A third-party tool enters the test setup, but only as a pinned, checked release, and only for the simulators.
- A slim simulator lacks services such as Spotlight or iCloud; a future UI test that needs one must keep its category
  (`simslim on --except <category>`).
