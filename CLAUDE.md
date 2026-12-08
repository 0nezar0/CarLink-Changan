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

## Porting upstream engine fixes

Lesson from 2.0.8 (December 2026): six DiPlay PRs (#1286, #1374, #1376, #1387, #1212, #1396)
went into one trial build together, none tested on a car. On the CS75 Plus (Allwinner T7,
Android 9), steering-wheel Next during wireless CarPlay then paused the iPhone after a fraction
of a second. Finding the cause took a build with the whole engine restored to 2.0.0 (2.0.9),
because the six could not be told apart.

- Port an upstream fix only when it solves a problem seen on this car or reported by drivers,
  not because upstream merged it. Fixes for other head units (BYD DiLink, MTK) can harm this one.
- Port one fix, or one closely related group, per trial build, and test it on the car before the
  next one goes in. Write in its `docs/VENDOR_CHANGES.md` row what was tested on the car.
- A trial build says in its release notes which engine fixes it adds, so a regression points at
  them.
- When a trial regresses and the cause is unclear, first build the previous engine with
  everything else unchanged: one car test then shows whether the engine is the cause.

## Facts that are easy to get wrong

- Connection changes (USB, Bluetooth, Wi-Fi Direct, hotspot, same Wi-Fi) are not done until they
  are verified on a real device; the emulator cannot test them. Say plainly when that was not done.
- The CarPlay authentication files are never committed (`~/.carlink-private/`).
- File modes are noise on this drive: `git config core.fileMode false` hides the 644→755 changes.
