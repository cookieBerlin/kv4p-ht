# ADR-0092: The privacy check skips commits of the original project

- **Status:** Accepted
- **Date:** 2026-12-28
- **Amends:** [ADR-0013](0013-ci-pr-gate.md) (privacy job)

## Context

The privacy job fails when a commit of a pull request names an author or committer
e-mail address that is not anonymous. A pull request that merges `upstream/main` also
brings the commits of the original project. Their authors chose their addresses, the
commits are public there, and the fork must not rewrite them.

## Considered options

1. **Skip the commits that `upstream/main` of the original project contains.**
2. **List the commits to skip** — a list to keep with every merge.
3. **Check the files only** — an own commit with a personal address would pass.

## Decision

Option 1. The job fetches `main` of the original project (`make upstream`), and
`privacy-check.sh` leaves out the commits it contains. All other commits, and the
files as before, are checked.

## Consequences

- Upstream merges pass, own commits are checked as before.
- The job needs the original project's repository; if it cannot be fetched, the job fails.
- Without `upstream/main` in a local checkout, all commits are checked.
