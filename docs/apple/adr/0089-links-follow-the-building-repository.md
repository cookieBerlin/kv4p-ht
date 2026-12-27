# ADR-0089: Links to the project follow the repository that built it

- **Status:** Accepted
- **Date:** 2026-12-27

## Context

Apps, website and generated texts named fixed repositories: the source code one fork, problem
reports another. A build from any other fork sent its users and their reports elsewhere. The
request: all links to this project's repository follow the git repository the build ran in.

## Decision

**One rule, `tools/repository-url.sh`**, used by the Gradle build, the Xcode build and the
scripts. The first plausible value counts:

1. `KV4P_REPOSITORY_URL`, `https://<host>/<owner>/<name>`, for source archives and other servers.
2. `GITHUB_SERVER_URL` and `GITHUB_REPOSITORY` in GitHub Actions. In a pull request from a fork
   this is the base repository.
3. The `origin` remote of the checkout, in https, ssh or scp form, if it is on github.com.
   A local git proxy, `http://<loopback>:<port>/git/<owner>/<name>`, stands for that repository
   on github.com.
4. The original project, `https://github.com/VanceVagell/kv4p-ht`, with a warning. It may lack
   the documents of the Apple app.

Only `https://<host>/<owner>/<name>` comes out. User names, tokens, local addresses and other
hosts of an `origin` remote never reach the app or the log, and nothing else about the build
machine is put into the app.

**How it reaches the apps**

- Android: `BuildConfig.REPOSITORY_URL`. Without `bash` it is empty and the issue button is
  hidden. On Windows the `bash` of Git for Windows is used.
- Apple: the build phase *Repository Address* writes `RepositoryURL.txt` into the app's
  resources, so Xcode, `make app`, TestFlight and sideload builds do the same. A generated
  file, unlike a build setting, is not cut off at `//` by xcconfig. It needs
  `ENABLE_USER_SCRIPT_SANDBOXING = NO` on the app target only, as it reads the git
  configuration. The app passes
  `ProjectLinks` into the packages; without the file it offers no links.
  `app-plist-check.sh` compares the file with the rule.

**Which links follow the building repository**

| Follows | Stays as written |
|---|---|
| Source code, new issue and manual links of both apps | Credits to the original project, its Play Store app and kv4p.com |
| Website: repository, licence, issues and file links | `website-src/`, the original project's website |
| What to Test, App Review notes, sideload source | Upstream issues (107, 310) and `docs/firmware-todo.md` |
| Website address in the store listing and docs | Data sources, third-party tools and libraries |
| Clone command in `README.md` | Bundle and iCloud identifiers, SonarCloud keys (no links) |
| | `microcontroller-src/`, accepted ADRs |

Links to files stay on `main` of that repository. Markdown in the repository uses relative links
or placeholders, as it cannot be generated: `{{repository}}` in the App Review notes is filled in
by `scripts/app-review-notes.sh`, and `tools/repository-url.sh pages` prints the website address
for the store listing.

## Consequences

- A repository with issues turned off gives an issue link that fails; no build asks the network.
- A fork on a server other than github.com needs GitHub Actions or `KV4P_REPOSITORY_URL`, and
  its links are GitHub-shaped.
- A source archive, or an `origin` behind an ssh host alias, links to the original project
  unless the address is given.
- Cloning under another `origin` than the published repository changes the links of the build.
