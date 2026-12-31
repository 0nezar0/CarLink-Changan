# CarLink

One Android app for car head units and tablets: an iPhone gets CarPlay (DiPlay engine,
`vendor/diplay`), an Android phone gets Android Auto (DiAuto engine, `vendor/diauto`, `:aa`
process), over USB or wirelessly.

Before any work here, load the `carlink-dev` skill (`.claude/skills/carlink-dev/SKILL.md`): it has
the architecture, the build and test loop (`.claude/skills/carlink-dev/scripts/dev.sh`), the vendor
rules and the commit rules. Use `carlink-device` for anything tested on the user's tablet.

## Two editions — do not mix them (owner's rule, most important)

This repository holds two separate apps on two branches: this modern edition ("CarLink Box") on
`main`, for the CS75 Plus 2023 and newer head units, and the **Lite** edition ("CarLink Box Lite")
on `legacy/android-4.4`, for old head units (Android 4.4.1 up to before 7.1). Keep every change on
the branch of the edition it is for, and never let one edition's work reach the other by accident:

- A commit changes one edition's files, never both. Never cherry-pick or merge between the two
  branches; port a fix by re-applying it, as its own commit, on the other branch.
- **Never push to `main`.** A change for this edition goes on a `claude/<topic>` branch off `main`
  for the owner (or the other developer) to review and merge. The Lite's own branch,
  `legacy/android-4.4`, is pushed to directly by whoever owns that work.
- Another developer pushes to these branches too. Always `git fetch` immediately before any push,
  rebase on the latest remote, and never force-push.
- The editions version and build independently: this edition uses `carlink.versionCode` and its
  own build workflow; the Lite uses `CARLINK_LEGACY_VERSION_CODE` and the "Build CarLink Box legacy"
  workflow on its branch. Never copy a version number across.
- When a change belongs in both editions, make two commits, one on each branch; a push to one does
  not reach the other. (The Lite branch carries its own `CLAUDE.md` with the same rule.)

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
