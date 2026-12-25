# CarLink

One Android app for car head units and tablets: an iPhone gets CarPlay (DiPlay engine,
`vendor/diplay`), an Android phone gets Android Auto (DiAuto engine, `vendor/diauto`, `:aa`
process), over USB or wirelessly.

Before any work here, load the `carlink-dev` skill (`.claude/skills/carlink-dev/SKILL.md`): it has
the architecture, the build and test loop (`.claude/skills/carlink-dev/scripts/dev.sh`), the vendor
rules and the commit rules. Use `carlink-device` for anything tested on the user's tablet.

## The engines' own agent files do not apply

`vendor/diplay/CLAUDE.md` and `vendor/diplay/AGENTS.md` are upstream DiPlay's instructions for the
standalone DiPlay app. In CarLink they are reference only. Where they differ, CarLink's rules win:

- Do not add settings to `DiPlayActivity` or any engine settings screen; the driver never sees
  them. Settings live in CarLink's UI (`app/.../ui/settings`) and reach the engines through
  `UnifiedSettings` and `CarPlaySettings`.
- CarLink follows the device language for English (default) and Arabic (`values-ar`, RTL). New
  CarLink strings go in `values/` with the `carlink_` prefix, and an Arabic translation in
  `values-ar/`. Other languages fall back to English.
- Change engine code only through small `// CarLink` hooks, each with a row in
  `docs/VENDOR_CHANGES.md`. Update an engine with the upstream-diff procedure in that file, never
  with `git subtree pull`.
- Build and test with `dev.sh build` and `dev.sh test`, not DiPlay's CI command.

## Credit what is taken from upstream

Anything taken from F-e-n-y-x's CarLink is credited the way that project credits this one ("from
0nezar0's Changan fork"): its `CHANGELOG.md` line ends with `(من CarLink للمطوّر F-e-n-y-x)`, and its
`docs/VENDOR_CHANGES.md` row and commit message name the original commit (owner's rule, 2026-12-25).

## Facts that are easy to get wrong

- Connection changes (USB, Bluetooth, Wi-Fi Direct, hotspot, same Wi-Fi) are not done until they
  are verified on a real device; the emulator cannot test them. Say plainly when that was not done.
- The CarPlay authentication files are never committed (`~/.carlink-private/`).
- File modes are noise on this drive: `git config core.fileMode false` hides the 644→755 changes.

## Changes need evidence

Agreed with the project owner on 2026-12-12, after a 2.0.28 condition added for a case that might
happen broke CarPlay's source release:

1. Fix only with evidence: a car log that shows the problem, or a defect the code shows will
   happen (not one that might). Check a reviewer's claim against the code before acting on it.
2. "Might happen" findings go on a list and are fixed only once a car log shows them.
3. Keep each change small and on its own, so a regression points at one change.
4. Behaviour proven in the car wins over a new idea; prefer going back to it over adding a condition.
5. The car decides, not unit tests or reviews. Say plainly when a change was not tried in the car.

## Official release requirement (owner, 2026-12-25)

- Before publishing the next official (stable) release, make Advanced diagnostics OFF for every
  installation on upgrade, including users who enabled it in earlier official or experimental
  builds. Implement a one-time stable-release migration, not a reset on every launch. A fresh
  installation defaults to OFF; after migration the user can enable it manually and that later
  choice must persist. Trial builds must not trigger the stable-release migration. Basic errors
  and the normal diagnostic log remain available. Add upgrade and restart tests before release.

## Build lineage and regression guard (owner, 2026-12-25)

- Before modifying or building, fetch the repository and identify the latest **owner-approved
  experimental baseline** from its exact signed successful GitHub Actions run, versionCode,
  branch and source SHA. A higher build number alone does not mean a newer code base.
- Work from that verified commit, not an older release branch or a stale checkout. Do not
  assume `release/cs75-2.5.1`, `main`, or a prior trial is up to date. If a new trial must be
  based on an older commit, obtain the owner's explicit approval and explain what will be lost.
- Before starting CI, show the base SHA and the candidate SHA, and verify their actual tree diff
  (`git diff <verified-base> <candidate>`, not only commits since a merge base). Preserve all
  previously approved fixes, diagnostics, privacy, settings and instructions. Bring over only
  the approved new change; do not silently drop or import pending experimental work.
- Before deliver/publish, verify the Actions run built the exact candidate SHA, that versionCode
  is higher than preceding trials, and tests, APK build and signer checks passed. Report the
  baseline and changes, and state what was not tested in the car.
- Concrete lesson: 10205 at `239018d6` was built from 10200 (`5694c79e`), although 10204
  (`71507c42`) was the newer successful baseline; it omitted the 10203/10204 frame diagnostics
  and the documented official-release diagnostics reset requirement. Never repeat this rollback.
  Pending changes on separate branches are not automatically approved for integration.

## When a build is made (owner, 2026-12-26)

The owner's words: «لن يتم بناء اي نسخه من قراءة تشخيص او اثنين باخطاء بسيطه. البناء يكون لاصلاح
مشكله موجوده فعلا وحلها موثوق.»

- No trial or release build comes from reading one or two logs, or for small or one-off errors.
  Report what a log shows and stop there; do not offer a build as the next step.
- A build is made only to fix a problem that really exists: seen again in car logs (or a defect the
  code shows will happen, as in "Changes need evidence"), with its cause found in the code.
- The fix must be trusted before it is built: the cause explains every log that shows the problem,
  the change is small, reviewed, and covered by tests. A guess, or a fix for a cause still uncertain,
  is not built; write it up as a note for the owner instead.
- Diagnostics-only changes (new log lines) follow the same rule: they go into the next build that
  is made for a real fix, not into a build of their own, unless the owner asks for one.
- Lesson: builds 10205–10207 were each made from one or two logs and none fixed the problem; the
  owner went back to 10204.
