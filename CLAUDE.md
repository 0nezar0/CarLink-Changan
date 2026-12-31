# CarLink Box Lite (legacy edition)

This branch, `legacy/android-4.4`, is the **Lite** edition for old head units (Android 4.4.1 up to
before 7.1): Changan and similar cars. The modern edition ("CarLink Box") lives on `main` and is a
different app. The same repository holds both.

## Two editions — do not mix them (owner's rule, most important)

The Lite and the modern edition are separate apps on separate branches. Keep every change on the
branch of the edition it is for, and never let one edition's work reach the other by accident:

- **Lite → `legacy/android-4.4` only.** Modern edition → `main` only. A commit changes one
  edition's files, never both. Never cherry-pick or merge between the two branches; port a fix by
  re-applying it, as its own commit, on the other branch.
- **Never push to `main`.** A change for the modern edition goes on a `claude/<topic>` branch off
  `main` for the owner (or the other developer) to review and merge. This branch, `legacy/android-4.4`,
  is the Lite's own branch and is pushed to directly.
- **Another developer pushes here too.** Always `git fetch` immediately before any push, and rebase
  on the latest remote; never force-push.
- The two editions version and build independently: Lite uses `CARLINK_LEGACY_VERSION_CODE` /
  `CARLINK_LEGACY_VERSION_NAME` in `gradle.properties` and the "Build CarLink Box legacy"
  workflow (`.github/workflows/build.yml` on this branch); the modern edition uses
  `carlink.versionCode` and its own workflow on `main`. Do not copy a version number across.
- When a change belongs in both editions, say so and make two commits, one on each branch; do not
  assume a push to one reaches the other.

## Lite essentials

- Modules `:common :shared :mobile :autoreceiver :hicarreceiver :carlinkreceiver`; package root
  `com.carlink.legacy`. Keep `minSdk 19`, a single `classes.dex` (no multidex, no desugaring), and
  the method-reference count below 65,536.
- New strings use the `carlink_` prefix and are added in **all 11 locales** (values, ar, de, es, fr,
  hu, it, ms, pt, tr, zh-rCN).
- Engine code (`vendor`, `xcertplay`, `openheadunit`) is touched only through small `// CarLink`
  hooks, each with a row in `docs/VENDOR_CHANGES.md`. The 4.4 engine is DiPlay-Legacy-Android 0.4.25.
- UI code taken from F-e-n-y-x's CarLink is credited `(من CarLink للمطوّر F-e-n-y-x)`.

## Commits and builds

- Commit author and committer: `nezar alhazmi <65570940+0nezar0@users.noreply.github.com>`.
  No AI attribution lines anywhere (commits, PRs, comments, code).
- Small commits, English imperative title, a body saying why, a unit test where it applies. Never
  mix a refactor with a fix. Bump the version code in its own commit.
- A build is made only after the owner asks, and only to fix a problem that really exists with a
  trusted fix — not from reading one or two logs. Say plainly when a change was not verified in the
  car; connection and video changes are not done until verified on a real device.
- Never weaken `scripts/check_legacy_apk.py` or any signature/version check. The CarPlay
  authentication files are never committed.
