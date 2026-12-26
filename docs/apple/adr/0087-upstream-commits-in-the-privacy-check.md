# ADR-0087: Commits of the original project in the privacy check

- **Status:** Proposed
- **Date:** 2026-12-26
- **Amends:** [ADR-0013](0013-ci-pr-gate.md) (the privacy check of commit metadata)

## Context

The privacy check (CLAUDE.md rule 6) fails a pull request if any of its commits has an author or committer e-mail
that is not a placeholder or a GitHub or Anthropic noreply address. The fork started on a commit of the original
project and never merged it since, so no pull request has brought in commits of others so far.

The back-merge of upstream 2.1 (milestone 10.1) brings in about 90 commits of the original project. Their authors
use their own e-mail addresses, as is usual there. The check fails on each of them. Rewriting them is no option: a
back-merge must keep upstream's history, or every later merge conflicts.

## Decision

- **The check skips commits that are in the original project's `main`.** It reads `refs/remotes/upstream/main` and
  checks only the commits of `<base>..<head>` that are not reachable from it. Our own commits, including the merge
  commit of a back-merge, stay fully checked.
- **CI fetches the original project's `main` first,** as its checkout has only the fork: the workflow sets
  `PRIVACY_FETCH_UPSTREAM=1`, and the script fetches from the one address it holds. Locally, the existing `upstream`
  remote serves, and the same variable refreshes it.
- **The files stay fully checked,** as before: the Apple paths may hold no personal e-mail address, whoever wrote
  them.
- **Rule 6 names the exception:** commits of the original project that a back-merge brings in keep their authors'
  metadata.

## Consequences

- A back-merge passes the check, and a personal e-mail in one of our commits still fails it.
- The check depends on the original project's repository being reachable in CI; if the fetch fails, the job fails
  and can be run again.
- A commit that is in a branch of the original project but not yet in its `main` is still flagged; a back-merge
  takes `main` only.
