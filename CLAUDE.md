# CarLinkBox Lite (legacy edition)

This branch, `legacy/android-4.4`, is the **Lite** edition for old head units (Android 4.4.1 up to
before 7.1): Changan and similar cars. The modern edition ("CarLinkBox") lives on `main` and is a
different app. The same repository holds both.

## Editions and naming

Use these terms with the owner:

- **«النسخة الكاملة»**: the modern/base edition, **CarLinkBox**, package `com.carlink.app.hudtest`,
  developed on `main` via `claude/<topic>` and trial branches.
- **«النسخة المخففة»**: the Lite edition, **CarLinkBox Lite**, package `com.carlink.app.legacy`,
  branch `legacy/android-4.4`.
- App names are exactly «CarLinkBox» and «CarLinkBox Lite»: one word, with no Changan or
  «CS75 Plus 2023» in the name. Only the name changed; keep the Downloads folders «CarLink Box» /
  «CarLink Box Lite» and the modern APK asset names, because the updater depends on them.
- F-e-n-y-x's app is called «CarLink», never «CarLink Box». The owner is the developer of CarLinkBox.

## Two editions — do not mix them (owner's rule, most important)

The Lite and the modern edition are separate apps on separate branches. Keep every change on the
branch of the edition it is for, and never let one edition's work reach the other by accident:

- **Lite → `legacy/android-4.4` only.** Modern edition → `main` via `claude/<topic>` and trial branches. A commit changes one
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
- A Lite official release must mention only Lite.

## Lite essentials

- Modules `:common :shared :mobile :autoreceiver :hicarreceiver :carlinkreceiver`; package root
  `com.carlink.legacy`. Keep `minSdk 19`, a single `classes.dex` (no multidex, no desugaring), and
  the method-reference count below 65,536.
- New strings use the `carlink_` prefix and are added in **all 11 locales** (values, ar, de, es, fr,
  hu, it, ms, pt, tr, zh-rCN).
- Engine code (`vendor`, `xcertplay`, `openheadunit`/`autoreceiver`) is touched only through small `// CarLink`
  hooks, each with a row in `docs/VENDOR_CHANGES.md`. The 4.4 engine is DiPlay-Legacy-Android 0.4.25.
- UI code taken from F-e-n-y-x's CarLink is credited `(من CarLink للمطوّر F-e-n-y-x)`.

## About page (both editions)

- Developer name: «nezar alhazmi», in English in every locale, with the nickname «0nezar0» under it.
- Project QR caption: «CarLinkBox · 0nezar0» / «CarLinkBox Lite · 0nezar0», styled like the
  F-e-n-y-x QR caption.
- Always show the contact email alhazmi.n.car@gmail.com, as text and as a mailto link. Never replace
  it with the GitHub noreply address.
- Text is organized, technical and free of repetition.

## Interface consistency

- Lite settings that do the same job as modern ones use the modern labels. Lite keeps its own
  colours and theme; its popups are dark like the app.
- Lite tabs match the modern edition in order, texts, options and sizes.
- The Lite updater matches the modern texts, dialogs and steps, in Lite colours.
- The OK key («زر OK يبقى للسيارة») is on by default for Changan in both editions.

## Commits and builds

- Commit author and committer: `nezar alhazmi <65570940+0nezar0@users.noreply.github.com>`.
  No AI attribution lines anywhere (commits, PRs, comments, code).
- Small commits, English imperative title, a body saying why, a unit test where it applies. Never
  mix a refactor with a fix. Bump the version code by hand, in its own commit.
- Lite: every new build bumps the patch; versionName «Lite v1.0.X», tag `lite-<code>`.
- Modern tags are `vX.Y.Z`; the updater accepts only that pattern.
- A build is made only after the owner asks («ابني», «بني» or «عطني نسخه»), and only to fix a problem that really exists with a
  trusted fix — not from reading one or two logs. Say plainly when a change was not verified in the
  car; connection and video changes are not done until verified on a real device.
- «نزلها في التطبيق» / «تجريبيه بالتطبيق» means publish a pre-release in
  `0nezar0/carlink-releases` with `--latest=false`. «اصدار رسمي» means a non-pre-release.
  Never change Latest without an explicit order.
- Release notes are in Arabic: list every real feature or fix since that edition's last OFFICIAL
  release. Leave out cosmetic changes (renames, wording, credits, email).
- Run tests and builds on GitHub Actions; never run local Gradle.
- No merge, tag, release, PR or force-push without explicit approval.
- Never weaken `scripts/check_legacy_apk.py` or any signature/version check. The CarPlay
  authentication files are never committed.

## Engineering

- Evidence first: label claims «مؤكدة» or «ممكنة».
- Privacy: no raw IPs, MACs, serials or personal data in logs or docs.
- Never use the word «الأصلي».
- Choose the safest way, not the shortest, and never weaken a check.
- Stop and tell the owner before any change that could harm existing work.
- After porting or rebasing the modern UI onto a new engine, re-check that earlier car fixes still
  exist. Example: the 10193 AutoKit guard in `SystemEventReceiver` was lost in the v1.1.2 rewire.
