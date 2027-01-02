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
- English is the source; other translations are welcome, one pull request per language with a named checker
  (`docs/TRANSLATING.md`). New CarLink strings use the `carlink_` prefix and are added in **all 11 locales**
  (values, ar, de, es, fr, hu, it, ms, pt, tr, zh-rCN). Never touch the engines' own `values-*` folders. Logs, the log
  summary and issue reports stay English (`AppLanguage.english(context)`).
- Change engine code (`vendor`, `xcertplay`, `openheadunit`/`autoreceiver`) only through small `// CarLink` hooks, each with a row in
  `docs/VENDOR_CHANGES.md`. Update an engine with the upstream-diff procedure in that file, never
  with `git subtree pull`.
- Run tests and builds on GitHub Actions; never run local Gradle.

## Editions and naming

Use these terms with the owner:

- **«النسخة الكاملة»**: the modern/base edition, **CarLinkBox**, package `com.carlink.app.hudtest`,
  developed on `main` via `claude/<topic>` and trial branches.
- **«النسخة المخففة»**: the Lite edition, **CarLinkBox Lite**, package `com.carlink.app.legacy`,
  branch `legacy/android-4.4`.
- App names are exactly «CarLinkBox» and «CarLinkBox Lite»: one word, with no Changan or
  «CS75 Plus 2023» in the name. Only the name changed; keep the Downloads folders «CarLink Box» /
  «CarLink Box Lite» and the modern APK asset names, because the updater depends on them.
- F-e-n-y-x's app is called «CarLink», never «CarLink Box». The owner is the developer of CarLinkBox. Credit format: `(من CarLink للمطوّر F-e-n-y-x)`.
- Never mix the editions: never cherry-pick or merge between them. Port a fix by re-applying it as
  its own commit. A Lite official release must mention only Lite.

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

## Facts that are easy to get wrong

- Connection changes (USB, Bluetooth, Wi-Fi Direct, hotspot, same Wi-Fi) are not done until they
  are verified on a real device; the emulator cannot test them. Say plainly when that was not done.
- The CarPlay authentication files are never committed (`~/.carlink-private/`).
- File modes are noise on this drive: `git config core.fileMode false` hides the 644→755 changes.

## Commits, versions and releases

- Commit author and committer: `nezar alhazmi <65570940+0nezar0@users.noreply.github.com>`.
  No AI attribution anywhere (commits, PRs, comments, code).
- Make small commits, each on its own, with a unit test where it applies. Never mix a refactor with a fix.
- Lite: every new build bumps the patch; versionName «Lite v1.0.X», tag `lite-<code>`.
- Modern tags are `vX.Y.Z`; the updater accepts only that pattern.
- Bump the version code by hand, in its own commit.
- Build only when the owner says «ابني», «بني» or «عطني نسخه».
- «نزلها في التطبيق» / «تجريبيه بالتطبيق» means publish a pre-release in
  `0nezar0/carlink-releases` with `--latest=false`. «اصدار رسمي» means a non-pre-release.
  Never change Latest without an explicit order.
- Release notes are in Arabic: list every real feature or fix since that edition's last OFFICIAL
  release. Leave out cosmetic changes (renames, wording, credits, email).
- No merge, tag, release, PR or force-push without explicit approval.

## Engineering

- Evidence first: label claims «مؤكدة» or «ممكنة».
- Privacy: no raw IPs, MACs, serials or personal data in logs or docs.
- Never use the word «الأصلي».
- Choose the safest way, not the shortest, and never weaken a check.
- Stop and tell the owner before any change that could harm existing work.
- After porting or rebasing the modern UI onto a new engine, re-check that earlier car fixes still
  exist. Example: the 10193 AutoKit guard in `SystemEventReceiver` was lost in the v1.1.2 rewire.

## Credit what is taken from upstream

Anything taken from F-e-n-y-x's CarLink is credited the way that project credits this one ("from
0nezar0's Changan fork"): its `CHANGELOG.md` line ends with `(من CarLink للمطوّر F-e-n-y-x)`, and its
`docs/VENDOR_CHANGES.md` row and commit message name the original commit (owner's rule, 2026-12-25).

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
