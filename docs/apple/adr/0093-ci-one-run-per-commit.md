# ADR-0093: CI checks a commit once, and leaves the Macs to what needs one

- **Status:** Proposed
- **Date:** 2026-12-28
- **Amends:** [ADR-0013](0013-ci-pr-gate.md) (privacy job) and
  [ADR-0079](0079-ci-skips-long-jobs-for-drafts.md) (which runs are cancelled)

## Context

A full run of the Apple CI takes 60 to 95 minutes, although its longest job takes about
30. In the runs looked at, no more than five macOS jobs ran at once, so the twelve UI
test jobs ([ADR-0072](0072-ui-tests-in-parallel.md)) wait for each other: a run needs
about four and a half hours of macOS time, spread over five machines. What counts is
therefore the macOS time in total, not the length of single jobs. Some of it was spent
for nothing:

- The workflow runs on pushes to `claude/**` and on pull requests. With an open pull
  request, each push started both, two full runs for one commit that shared the five
  machines.
- A push to a branch without a pull request did not cancel the run before it, but
  waited for it to end.
- The privacy job, which only runs git, grep and awk, took one of the five machines.

## Considered options

1. **No runs on pushes to `claude/**`** — a branch without a pull request is not checked.
2. **One concurrency group for both events of a branch** — which of the two runs is
   cancelled is left to chance, and it leaves a cancelled check on the commit.
3. **The run of a push skips its jobs if its branch has an open pull request.**
4. **One build for all UI test jobs** — a build takes about 1.5 minutes per job, so it
   would save a few minutes per run at most, and every job would wait for it.
5. **Fewer devices or selections per pull request** — faster, but finds less.

## Decision

Option 3, with two smaller steps:

- The `changes` job asks GitHub whether the pushed branch has an open pull request in
  this repository (`make covered`, `scripts/pull-request-covers.sh`). If so, it sets no
  outputs, and all other jobs are skipped. It never does so for `main`, and if GitHub
  does not answer, the jobs run.
- A new push cancels the run before it on every branch but `main`.
- `privacy` runs on `ubuntu-latest`.

## Consequences

- A push to a branch with a pull request costs one full run instead of two.
- Opening a pull request for a commit already pushed still checks it a second time.
- GitHub starts no `pull_request` run while a pull request has merge conflicts. A push
  then runs no tests until the conflicts are solved; it could not be merged anyway.
- A push to the branch of a draft skips the long jobs as well, as ADR-0079 intends.
- A run superseded by a newer push to its branch shows as cancelled.
