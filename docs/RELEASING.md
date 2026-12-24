# Releasing CarLink

> **This private build (CS75 Plus 2023):** public releases, which the in-app updater reads from
> `ReleaseRepo.OWNER_REPO` (`app/.../update/ReleaseInfo.kt`, today `0nezar0/carlink-releases`)
> without signing in, are built, signed and published from the maintainer's computer with
> `scripts/release.sh`. A published release needs the tag `vX.Y` (or `vX.Y.Z`), the assets
> `CarLinkBox-CS75Plus2023-vX.Y.Z.apk` and `…apk.sha256` (and, while builds up to 2.5.3 are installed, the same APK as `CarLink-CS75Plus2023-vX.Y.Z.apk` with its `.sha256`), a `carlink.versionCode` strictly higher
> than every already published release (including pre-releases), package
> `com.carlink.app.hudtest`, and the signing key pinned in `ReleaseKey`
> (`4B:19:4C:…:4A:6B`). There is also a manual GitHub Actions workflow, "Build CarLink"
> ([`.github/workflows/build.yml`](../.github/workflows/build.yml), started from Actions › Build
> CarLink › Run workflow), that builds a release or debug APK as a private artifact of this
> repository; it does not publish to `carlink-releases`. The workflow runs
> `scripts/check-version-code.sh` before those APKs are built.

Public releases are built, signed and uploaded **on the maintainer's computer** with
`scripts/release.sh`. Two things for that path exist only on that computer: the release signing
key and the CarPlay accessory identity (`offline-mfi/`). There is no automatic CI: tests run
locally (`dev.sh test`, and `scripts/release.sh` runs them before every release). The manual
"Build CarLink" workflow is a separate, on-demand APK build; it does not replace
`scripts/release.sh`.

Installed copies of CarLink find new versions through GitHub's releases API on
`0nezar0/carlink-releases` and install them only after checking them (see "What the app checks"
below). A public release is therefore published with the asset names and package
`scripts/release.sh` produces.

## Versions

- Set both numbers in `gradle.properties`. `carlink.versionName` is `CS75 Plus 2023 vX.Y.Z`
  (for example `CS75 Plus 2023 v2.0.3`). `carlink.versionCode` is an integer you raise by hand
  for every published APK (`10095` for 2.0.2, `10096` for 2.0.3).
- Do not compute `versionCode` as `major * 10000 + minor * 100 + patch`. That formula gives
  `20003` for 2.0.3, which is not this build's series. The in-app updater
  (`UpdateVerifier`) installs an APK only when its `versionCode` is strictly greater than the
  one already on the car (`NOT_NEWER` otherwise), so a forgotten bump or a computed number
  would never install.
- Before a build that may be shipped, `scripts/check-version-code.sh` compares
  `carlink.versionCode` with every non-draft release in `0nezar0/carlink-releases`, including
  pre-releases, by reading `versionCode` from each `CarLink-CS75Plus2023-vX.Y.Z.apk`. It fails
  when the new number is not strictly greater. On the "Build CarLink" workflow the check is
  **strict** (the job fails) for `v*` tags, pushes to `main`, and `workflow_dispatch` runs in
  `release` mode; it only **warns** on other branches and on `validate` builds, so a test
  build of the same version can still run. `scripts/release.sh` always uses the strict check.
- If the GitHub releases API or an APK download cannot be reached, the script prints a loud
  "INCONCLUSIVE" warning and does not fail the job. That is not a pass: do not publish until
  the check has run successfully against the live releases.
- The Git tag and GitHub release (in `0nezar0/carlink-releases`) are `vX.Y.Z`; the assets are
  `CarLink-CS75Plus2023-vX.Y.Z.apk` and `CarLink-CS75Plus2023-vX.Y.Z.apk.sha256`. The app
  ignores releases with other tags or asset names and drafts, and offers pre-releases only to
  copies with "Get test versions" on (see "Test versions"). The package inside the APK is
  `com.carlink.app.hudtest`.
- `CHANGELOG.md` gets a `## [X.Y.Z] - YYYY-MM-DD` section, written for drivers. Its text becomes
  the release notes that the update popup shows (unless you pass `--notes-file`).

## The release page

The GitHub release page is the changelog text, then a line that is exactly `<!-- more -->`,
then `scripts/release-notes-footer.md` with its placeholders filled in (`{{TAG}}`, `{{APK}}`,
`{{SIZE}}`, `{{SHA256}}`, `{{CERT}}`): screenshots, download and install steps, the checksum
and signing certificate, the CarPlay notice, and source and license. `scripts/release.sh`
refuses to publish a page that still contains a `{{placeholder}}`.

- **The in-app popup shows only the text above `<!-- more -->`** (`ReleaseInfo.MORE_MARKER`), so
  keep everything a driver should read in the popup above it, and the install material below.
- If your notes file already contains a `<!-- more -->` line, the script adds no footer: you
  then write the whole page yourself.
- Keep the footer consistent with the README: the same CarPlay notice, the same "Android 7.1 or
  newer", the same certificate fingerprint and the same Diagnostics path. When you change one,
  change the other. A published page can be edited on GitHub (or with `gh release edit`)
  without touching its assets.

## The signing key

| File | Holds |
|---|---|
| `~/.carlink-private/release/carlink-release.jks` | the release keystore |
| `~/.carlink-private/release/signing.env` | `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` (read by `app/build.gradle.kts`) |
| `~/.carlink-private/offline-mfi/` | the CarPlay accessory identity (`identity.pk8`, `certificate.p7b`) |

The certificate's SHA-256 is
`4B:19:4C:0C:5D:3F:25:BB:65:92:77:71:C3:0E:5A:78:BB:57:A4:AC:A1:E8:5B:AB:D7:63:B0:3D:D9:55:4A:6B`.
It is pinned in `app/src/main/java/com/carlink/app/update/UpdateVerifier.kt` (`ReleaseKey`), and
`scripts/release.sh` reads it from there.

**Back the key up.** Copy `~/.carlink-private/` (keystore, `signing.env` and `offline-mfi/`) to
at least two places you control and that are not this computer, for example an encrypted USB
stick and an encrypted password-manager attachment. Keep the passwords with it.

**If the key is lost, nobody can update CarLink any more.** Android installs an update only when
it is signed with the same key as the installed app, and the in-app updater refuses any other
key. A new key would mean a new app: every user would have to uninstall CarLink (losing its
settings and phone pairings) and install it again by hand. If the key leaks, anyone can sign an
"update" that installed copies would accept; treat it like a password.

Never commit any of these files. `.gitignore` blocks `*.jks`, `*.keystore`, `*.pk8`, `*.p7b`,
`*.apk` and `dist/`, but check `git status` anyway.

## Release steps

1. On `main`, with everything committed and pushed: set `carlink.versionName` and a higher
   `carlink.versionCode` in `gradle.properties`, and add the `CHANGELOG.md` section. Commit and push.
2. Build and check, without publishing:

   ```sh
   scripts/release.sh 2.0.4
   ```

   It stops with `release: ERROR: …` at the first problem. In order it checks that:
   1. the tree is clean, the branch is `main`, `carlink.versionName` is `CS75 Plus 2023 v2.0.4`,
      and `carlink.versionCode` is strictly greater than every published release (including
      pre-releases) in `0nezar0/carlink-releases`;
   2. `~/.carlink-private/release/signing.env` exists and sets all four signing variables (it is
      sourced, never printed);
   3. `~/.carlink-private/offline-mfi/identity.pk8` exists (`DIPLAY_AUTH_ASSETS_DIR` is set to
      `~/.carlink-private`, so the APK carries CarPlay's identity);
   4. `dev.sh test` passes (resource collisions and all unit-test suites);
   5. `:app:assembleRelease` builds (R8 and lint vital);
   6. `apksigner verify --print-certs` shows exactly one signer, the pinned certificate; the APK
      contains `assets/offline-mfi/`; it is not debuggable; and its package, versionCode and
      versionName are right;
   7. it copies the APK to `dist/CarLink-CS75Plus2023-v2.0.4.apk` and writes
      `dist/CarLink-CS75Plus2023-v2.0.4.apk.sha256`.
3. Install `dist/CarLink-CS75Plus2023-v2.0.4.apk` on the test tablet or in the car and check
   CarPlay and Android Auto over USB and wirelessly. The release package
   `com.carlink.app.hudtest` is the package already installed in the car (the "Build CarLink"
   workflow also builds with `-Pcarlink.applicationId=com.carlink.app.hudtest`).
4. Publish:

   ```sh
   scripts/release.sh 2.0.4 --publish                 # notes from CHANGELOG.md
   scripts/release.sh 2.0.4 --notes-file notes.md --publish
   ```

   This repeats every check and the build, then also requires that `main` equals `origin/main`
   (the release's source must be public under the AGPL), that the tag does not exist yet, that
   `0nezar0/carlink-releases` does not already have that release, and that `gh` is logged in.
   It then creates the annotated tag `v2.0.4`, pushes it, and runs
   `gh release create v2.0.4 dist/CarLink-CS75Plus2023-v2.0.4.apk dist/CarLink-CS75Plus2023-v2.0.4.apk.sha256 -R 0nezar0/carlink-releases --title
   "CarLink CS75 Plus 2023 v2.0.4" --notes-file … --latest` (a full release, not a pre-release, marked latest),
   with the notes followed by `<!-- more -->` and the footer (see "The release page").
   Installed copies see it within six hours.

## Test versions (pre-releases)

A test version is an ordinary release (same `vX.Y.Z` tag, same two assets, same key and checks)
that GitHub marks as a pre-release. Only copies with Settings › About › **Get test versions** on
see it: they read `GET /repos/0nezar0/carlink-releases/releases?per_page=20` instead of
`releases/latest` and take the highest usable version, pre-release or not
(`ReleaseParser.newest`). Every other copy keeps reading `releases/latest`, which GitHub never
points at a pre-release. The download is verified exactly as for a release.

```sh
scripts/release.sh 2.0.4                          # build and check, as for a release
scripts/release.sh 2.0.4 --prerelease --publish   # tag v2.0.4, "CarLink CS75 Plus 2023 v2.0.4 (تجريبي)"
```

`--prerelease` changes only the last step: `gh release create … -R 0nezar0/carlink-releases --prerelease --latest=false`.
All checks (branch `main` equal to `origin/main`, the changelog section, tests, signer, versionCode) still run.

- The versionCode is used up: the next build, test or release, needs a higher `carlink.versionCode`.
- To make a tested pre-release the release for everyone, without rebuilding:
  `gh release edit v2.0.4 -R 0nezar0/carlink-releases --prerelease=false --latest` (and edit the title).
  Do this only when you mean that release to become Latest; v2.0.0 is the current Latest until
  you choose otherwise.
- A driver who turns test versions off keeps the installed test version until a higher release
  appears; Android cannot install a lower versionCode over it.

A rehearsal on another branch: `CARLINK_RELEASE_ALLOW_BRANCH=1 scripts/release.sh 2.0.4`. It runs
every check except the branch and refuses `--publish`.

If publishing fails after the tag was pushed, finish the release in GitHub's web page on
`0nezar0/carlink-releases` with the two files from `dist/`, or delete the tag
(`git push origin :refs/tags/v2.0.4` and `git tag -d v2.0.4`) and run the script again. Never
replace the assets of a published release: copies that already downloaded it would see a
checksum mismatch. Publish a new patch version instead.

## What the app checks

The updater lives in `app/src/main/java/com/carlink/app/update/` (logic, no UI) and
`ui/update/UpdateDialog.kt` (the popup).

- Only the release package `com.carlink.app.hudtest`, signed with the pinned key, checks for updates.
  Debug builds and builds signed with any other key never do.
- `GET https://api.github.com/repos/0nezar0/carlink-releases/releases/latest` (with "Get test versions"
  on, `releases?per_page=20`, pre-releases included; turning it on makes a check due), at most every 6 hours
  (Home in front, setup finished, "Automatically check for updates" on, and no projection
  session starting, running or asking to switch), or when the driver taps Check for updates.
  GitHub's rate limits (403/429) are handled quietly.
- A release is offered when its tag `vX.Y.Z` is newer than the installed version and the driver
  has not chosen "Ignore this version" for that tag.
- The APK is downloaded into the app's cache. Before installing, all three must pass, or the file
  is deleted and the popup says why: its SHA-256 equals the `.sha256` asset; PackageManager reads
  it as `com.carlink.app.hudtest` with a higher versionCode; its only signer is the pinned certificate.
- It is installed with a PackageInstaller session. When Android does not yet allow CarLink to
  install apps, the popup explains it and opens "Install unknown apps" for CarLink; the install
  continues when CarLink comes back to the front.
